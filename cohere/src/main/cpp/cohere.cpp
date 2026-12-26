#include "cohere.h"

#include <algorithm>
#include <vector>

#include "llama.h"
#include "llama-cpp.h"
#include "mtmd.h"
#include "mtmd-helper.h"

namespace {

constexpr int SAMPLE_RATE = 16000;
constexpr int CONTEXT = 1024;

struct MtmdFree { void operator()(mtmd_context * p) const { mtmd_free(p); } };
struct BitmapFree { void operator()(mtmd_bitmap * p) const { mtmd_bitmap_free(p); } };
struct ChunksFree { void operator()(mtmd_input_chunks * p) const { mtmd_input_chunks_free(p); } };

std::vector<llama_token> tokenize(const llama_vocab * vocab, const std::string & text) {
    std::vector<llama_token> tokens(text.size() + 8);
    const int n = llama_tokenize(vocab, text.data(), (int32_t) text.size(), tokens.data(), (int32_t) tokens.size(), false, true);
    tokens.resize(std::max(n, 0));
    return tokens;
}

void append_piece(const llama_vocab * vocab, llama_token token, std::string & out) {
    char buffer[256];
    // special = false: i segnali di servizio del modello non finiscono nel testo.
    const int n = llama_token_to_piece(vocab, token, buffer, sizeof(buffer), 0, false);
    if (n > 0) out.append(buffer, n);
}

// Fa leggere al modello i segnali o la parola appena scritta e prepara la scelta della successiva.
bool decode(llama_context * context, llama_batch_ext * batch, const std::vector<llama_token> & tokens, llama_pos & past) {
    llama_batch_ext_clear(batch);
    int32_t index = -1;
    for (llama_token token : tokens) {
        index = llama_batch_ext_add_token(batch, 0, token);
        if (index < 0) return false;
        llama_batch_ext_set_pos(batch, index, &past);
        past++;
    }
    llama_batch_ext_set_output_logits(batch, index, true);
    return llama_process(context, LLAMA_PROCESS_TYPE_DECODE, batch) == 0;
}

}

struct CohereModel::Parts {
    llama_model_ptr model;
    llama_context_ptr context;
    std::unique_ptr<mtmd_context, MtmdFree> audio;
    llama_sampler_ptr sampler;
};

CohereModel::~CohereModel() = default;

std::unique_ptr<CohereModel> CohereModel::load(const std::string & text_path, const std::string & audio_path, int threads) {
    ggml_backend_load_all();
    auto parts = std::make_unique<Parts>();

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    parts->model.reset(llama_model_load_from_file(text_path.c_str(), model_params));
    if (!parts->model) return nullptr;

    llama_context_params context_params = llama_context_default_params();
    context_params.n_ctx = CONTEXT;
    context_params.n_batch = CONTEXT;
    context_params.n_ubatch = CONTEXT;
    context_params.n_threads = threads;
    context_params.n_threads_batch = threads;
    parts->context.reset(llama_init_from_model(parts->model.get(), context_params));
    if (!parts->context) return nullptr;

    mtmd_context_params audio_params = mtmd_context_params_default();
    audio_params.use_gpu = false;
    audio_params.print_timings = false;
    audio_params.n_threads = threads;
    audio_params.warmup = false;
    parts->audio.reset(mtmd_init_from_file(audio_path.c_str(), parts->model.get(), audio_params));
    if (!parts->audio || !mtmd_support_audio(parts->audio.get())) return nullptr;

    parts->sampler.reset(llama_sampler_init_greedy());
    std::unique_ptr<CohereModel> result(new CohereModel());
    result->parts = std::move(parts);
    return result;
}

bool CohereModel::transcribe(const float * samples, size_t count, const std::string & language, std::string & text) {
    text.clear();
    llama_context * context = parts->context.get();
    const llama_vocab * vocab = llama_model_get_vocab(parts->model.get());

    // La lingua è un segnale del modello: se non lo conosce, la riconosce da solo.
    std::string tag = "<|" + language + "|>";
    if (language == "auto" || tokenize(vocab, tag).size() != 1) tag = "<|unklang|>";
    // L'ordine è quello ufficiale del modello (processor_config.json). Il primo segnale manca nel
    // modello di conversazione dei file GGUF: senza, con una lingua fissa le prime parole escono sbagliate.
    std::vector<llama_token> prompt = tokenize(vocab, "<|startofcontext|><|startoftranscript|><|pnc|><|verbatim|>" + tag);
    const llama_token first = llama_model_decoder_start_token(parts->model.get());
    if (first < 0 || prompt.size() != 5) return false;
    prompt.insert(prompt.begin(), first);

    std::unique_ptr<mtmd_bitmap, BitmapFree> bitmap(mtmd_bitmap_init_from_audio(count, samples));
    std::unique_ptr<mtmd_input_chunks, ChunksFree> chunks(mtmd_input_chunks_init());
    const std::string marker = mtmd_default_marker();
    const mtmd_input_text input = { marker.data(), marker.size(), false, true };
    const mtmd_bitmap * bitmaps[] = { bitmap.get() };
    if (mtmd_tokenize(parts->audio.get(), chunks.get(), &input, bitmaps, 1) != 0) return false;

    // Un vocale lungo arriva già diviso in pezzi di 30-35 secondi, tagliati nelle pause.
    // Il modello ne ascolta uno per volta: ogni pezzo riparte da zero.
    llama_batch_ext_ptr batch(llama_batch_ext_init(context));
    for (size_t a = 0; a < mtmd_input_chunks_size(chunks.get()); a++) {
        const mtmd_input_chunk * piece = mtmd_input_chunks_get(chunks.get(), a);
        if (mtmd_input_chunk_get_type(piece) != MTMD_INPUT_CHUNK_TYPE_AUDIO) continue;
        llama_memory_clear(llama_get_memory(context), true);
        llama_pos past = 0;
        if (mtmd_helper_eval_chunk_single(parts->audio.get(), context, piece, 0, 0, CONTEXT, false, &past) != 0) return false;
        past = 0; // l'audio non occupa posizioni nel testo
        if (!decode(context, batch.get(), prompt, past)) return false;

        std::string part;
        llama_token last = -1;
        int repeats = 0;
        while (past < CONTEXT - 1) {
            llama_token token = llama_sampler_sample(parts->sampler.get(), context, -1);
            if (llama_vocab_is_eog(vocab, token)) break;
            // Se il modello si incanta sulla stessa parola, ci si ferma.
            repeats = token == last ? repeats + 1 : 0;
            if (repeats > 12) break;
            last = token;
            append_piece(vocab, token, part);
            if (!decode(context, batch.get(), { token }, past)) return false;
        }
        const size_t start = part.find_first_not_of(" \n");
        if (start == std::string::npos) continue;
        if (!text.empty()) text += ' ';
        text += part.substr(start);
    }
    return true;
}

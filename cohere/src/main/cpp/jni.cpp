// Ponte tra Kotlin e il modello: lo carica, trascrive un vocale già decodificato in campioni
// a 16 kHz e restituisce il testo.
#include <jni.h>
#include <android/log.h>
#include <exception>
#include <string>
#include "cohere.h"
#include "llama.h"
#include "mtmd-helper.h"

#define TAG "NtnCohere"

static void log_errors(ggml_log_level level, const char * text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR) __android_log_write(ANDROID_LOG_ERROR, TAG, text);
}

static std::string to_string(JNIEnv * env, jstring value) {
    const char * chars = env->GetStringUTFChars(value, nullptr);
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_it_ntngram_app_cohere_CohereNative_init(JNIEnv * env, jobject, jstring text_path, jstring audio_path, jint threads) {
    llama_log_set(log_errors, nullptr);
    mtmd_helper_log_set(log_errors, nullptr);
    try {
        return reinterpret_cast<jlong>(CohereModel::load(to_string(env, text_path), to_string(env, audio_path), threads).release());
    } catch (const std::exception & e) {
        __android_log_write(ANDROID_LOG_ERROR, TAG, e.what());
        return 0;
    }
}

JNIEXPORT void JNICALL
Java_it_ntngram_app_cohere_CohereNative_free(JNIEnv *, jobject, jlong model) {
    delete reinterpret_cast<CohereModel *>(model);
}

// Restituisce il testo in UTF-8 come byte (la decodifica la fa Kotlin, che tollera i byte
// sbagliati), oppure null se la trascrizione non è riuscita.
JNIEXPORT jbyteArray JNICALL
Java_it_ntngram_app_cohere_CohereNative_transcribe(JNIEnv * env, jobject, jlong model, jstring language, jfloatArray samples) {
    const std::string lang = to_string(env, language);
    jfloat * data = env->GetFloatArrayElements(samples, nullptr);
    std::string text;
    bool done = false;
    try {
        done = reinterpret_cast<CohereModel *>(model)->transcribe(data, env->GetArrayLength(samples), lang, text);
    } catch (const std::exception & e) {
        __android_log_write(ANDROID_LOG_ERROR, TAG, e.what());
    }
    env->ReleaseFloatArrayElements(samples, data, JNI_ABORT);
    if (!done) return nullptr;
    jbyteArray bytes = env->NewByteArray((jsize) text.size());
    env->SetByteArrayRegion(bytes, 0, (jsize) text.size(), reinterpret_cast<const jbyte *>(text.data()));
    return bytes;
}

JNIEXPORT jstring JNICALL
Java_it_ntngram_app_cohere_CohereNative_systemInfo(JNIEnv * env, jobject) {
    return env->NewStringUTF(llama_print_system_info());
}

}

// Trascrizione con Cohere Transcribe 2.0 Nano, eseguito da llama.cpp. Non dipende da Android:
// lo stesso file si può compilare e provare su un computer.
#pragma once

#include <cstddef>
#include <memory>
#include <string>

class CohereModel {
public:
    // Carica le due parti del modello (testo e audio); null se un file non è valido.
    static std::unique_ptr<CohereModel> load(const std::string & text_path, const std::string & audio_path, int threads);
    ~CohereModel();

    // Campioni mono a 16 kHz. language: un codice come "it", oppure "auto". False se non riesce.
    bool transcribe(const float * samples, size_t count, const std::string & language, std::string & text);

private:
    CohereModel() = default;
    struct Parts;
    std::unique_ptr<Parts> parts;
};

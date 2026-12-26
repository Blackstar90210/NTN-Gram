# Componenti di terzi · Third-party components

**[🇮🇹 Italiano](#italiano)** · **[🇬🇧 English](#english)**

<a name="italiano"></a>

## 🇮🇹 Italiano

NTN-Gram (il codice di questo repository) è sotto GPL 3.0: vedi [`LICENSE`](../LICENSE) e
[`ECCEZIONE_GPL.md`](../ECCEZIONE_GPL.md). I componenti qui sotto restano dei loro autori.
Il loro codice non sta nel repository (tranne i caratteri); quasi tutti finiscono nell'APK.

| Componente | Autori | A cosa serve | Licenza |
|---|---|---|---|
| [TDLib](https://github.com/tdlib/td) | Aliaksei Levin, Arseny Smirnov | Collegamento a Telegram | [BSL 1.0](TDLib-BSL-1.0.txt) |
| [OpenSSL](https://openssl-library.org) | The OpenSSL Project Authors | Cifratura, dentro TDLib | [Apache 2.0](Apache-2.0.txt) |
| [llama.cpp e ggml](https://github.com/ggml-org/llama.cpp) | The ggml authors | Trascrizione dei vocali | [MIT](llama.cpp-MIT.txt) |
| [JSON for Modern C++](https://github.com/nlohmann/json) | Niels Lohmann | Usato da llama.cpp | [MIT](nlohmann-json-MIT.txt) |
| [Lottie](https://github.com/airbnb/lottie-android) | Airbnb, Inc. | Sticker animati | [Apache 2.0](Apache-2.0.txt) |
| [Firebase Cloud Messaging](https://github.com/firebase/firebase-android-sdk) | Google | Notifiche | [Apache 2.0](Apache-2.0.txt); usa Google Play services, con i termini di Google |
| Android Jetpack, Compose, Kotlin e coroutine | Google, JetBrains | Base dell'app | [Apache 2.0](Apache-2.0.txt) |
| [Glyph Matrix SDK](https://github.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit) | Nothing Technology Limited | Glyph Matrix | [Licenza di Nothing](https://github.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit/blob/main/LICENSE.md) (non è software libero) |
| Geist | Vercel | Carattere del testo | [OFL 1.1](Geist-OFL.txt) |
| Gelasio | Eben Sorkin | Carattere dei titoli | [OFL 1.1](Gelasio-OFL.txt) |
| Doto | Oliver Lalan | Numeri a punti | [OFL 1.1](Doto-OFL.txt) |

Il modello di trascrizione (Cohere Transcribe, Apache 2.0) non è incluso: lo scarica chi usa
la trascrizione.

<a name="english"></a>

## 🇬🇧 English

NTN-Gram (the code in this repository) is under GPL 3.0: see [`LICENSE`](../LICENSE) and
[`ECCEZIONE_GPL.md`](../ECCEZIONE_GPL.md#english). The components below belong to their authors.
Their code is not in the repository (except the fonts); almost all of them end up in the APK.

| Component | Authors | Purpose | License |
|---|---|---|---|
| [TDLib](https://github.com/tdlib/td) | Aliaksei Levin, Arseny Smirnov | Connection to Telegram | [BSL 1.0](TDLib-BSL-1.0.txt) |
| [OpenSSL](https://openssl-library.org) | The OpenSSL Project Authors | Encryption, inside TDLib | [Apache 2.0](Apache-2.0.txt) |
| [llama.cpp and ggml](https://github.com/ggml-org/llama.cpp) | The ggml authors | Voice message transcription | [MIT](llama.cpp-MIT.txt) |
| [JSON for Modern C++](https://github.com/nlohmann/json) | Niels Lohmann | Used by llama.cpp | [MIT](nlohmann-json-MIT.txt) |
| [Lottie](https://github.com/airbnb/lottie-android) | Airbnb, Inc. | Animated stickers | [Apache 2.0](Apache-2.0.txt) |
| [Firebase Cloud Messaging](https://github.com/firebase/firebase-android-sdk) | Google | Notifications | [Apache 2.0](Apache-2.0.txt); uses Google Play services, under Google's terms |
| Android Jetpack, Compose, Kotlin and coroutines | Google, JetBrains | App foundation | [Apache 2.0](Apache-2.0.txt) |
| [Glyph Matrix SDK](https://github.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit) | Nothing Technology Limited | Glyph Matrix | [Nothing's license](https://github.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit/blob/main/LICENSE.md) (not free software) |
| Geist | Vercel | Text font | [OFL 1.1](Geist-OFL.txt) |
| Gelasio | Eben Sorkin | Heading font | [OFL 1.1](Gelasio-OFL.txt) |
| Doto | Oliver Lalan | Dotted numbers | [OFL 1.1](Doto-OFL.txt) |

The transcription model (Cohere Transcribe, Apache 2.0) is not included: it is downloaded by those
who use transcription.

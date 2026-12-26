# R8 toglie il codice che l'app non usa. I nomi restano quelli veri: il registro diagnostico
# deve restare leggibile, e il guadagno di spazio a cambiarli è piccolo.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# TDLib: la parte nativa cerca per nome tutte le classi, i campi e i costruttori.
-keep class org.drinkless.tdlib.** { *; }

# Kit Glyph Matrix di Nothing: parla con il servizio di sistema del telefono.
-keep class com.nothing.ketchum.** { *; }

# Trascrizione: i metodi chiamati dalla libreria nativa.
-keep class it.ntngram.app.cohere.** { *; }

# Firebase (notifiche): crea questi componenti per nome.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

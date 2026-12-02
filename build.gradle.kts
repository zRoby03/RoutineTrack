// Versioni dei plugin centralizzate alla radice, applicate poi dal modulo app.
// apply false li rende disponibili senza trattare il progetto radice come un'app Android.
plugins {
    // Android Gradle Plugin gestisce varianti, risorse, Manifest e creazione dell'APK.
    id("com.android.application") version "9.2.1" apply false
    // Versioni coerenti del compilatore Kotlin e del plugin Compose.
    id("org.jetbrains.kotlin.android") version "2.2.10" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
    // KSP genera codice a partire dalle annotazioni Room senza modificare i sorgenti scritti a mano.
    id("com.google.devtools.ksp") version "2.3.2" apply false
}

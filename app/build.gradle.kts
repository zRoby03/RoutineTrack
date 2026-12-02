// Plugin del modulo: applicazione Android, compilazione Kotlin/Compose e generazione codice Room con KSP.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Retrofit richiede una base URL con slash finale, ottenuta senza modificare l'URL configurato altrove.
fun normalizeBaseUrl(value: String): String {
    val trimmed = value.trim()
    return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
}

// Protegge slash inversi e virgolette nel literal Java generato per BuildConfig.
fun escapeBuildConfigString(value: String): String {
    return value.replace("\\", "\\\\").replace("\"", "\\\"")
}

// Precedenza: proprieta Gradle, variabile di ambiente, infine URL non operativo di esempio.
// Questa configurazione viene incorporata nell'APK, non letta dal .env del backend a runtime.
val routineTrackApiBaseUrl = normalizeBaseUrl(
    providers.gradleProperty("ROUTINETRACK_API_BASE_URL")
        .orElse(providers.environmentVariable("ROUTINETRACK_API_BASE_URL"))
        .orElse("https://example.invalid/")
        .get()
)

// Configurazione Android del modulo, con namespace del codice e versione SDK usata per compilare.
android {
    namespace = "com.example.routinetrack"
    compileSdk = 36

    defaultConfig {
        // Identificatore dell'app installata, requisiti minimi, target e versione del pacchetto distribuito.
        applicationId = "com.example.routinetrack"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        // Campo generato letto da RetrofitClient: non contiene credenziali del database.
        buildConfigField("String", "API_BASE_URL", "\"${escapeBuildConfigString(routineTrackApiBaseUrl)}\"")
    }

    // Abilita la UI Compose e la classe BuildConfig necessaria alla base URL parametrica.
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Mantiene coerente il livello Java del sorgente Android con il target JVM Kotlin sottostante.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Opzioni del compilatore Kotlin, non una dipendenza runtime aggiunta all'app.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Directory degli schemi Room esportati, utile per versionare e verificare le migrazioni.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Estensioni AndroidX, Lifecycle e integrazione Compose/ViewModel usate dagli stati delle schermate.
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")
    implementation("androidx.activity:activity-compose:1.8.2")

    // BOM allinea le versioni dei componenti Compose, mentre Material 3 fornisce controlli e tema.
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // Navigazione dichiarativa tra destinazioni Compose con argomenti e back stack.
    implementation("androidx.navigation:navigation-compose:2.8.3")

    // Coroutine Android per viewModelScope e raccolta reattiva dei flussi.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Runtime Room, API coroutine/Flow e processore KSP che genera implementazioni dei DAO.
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")

    // HTTP con Retrofit/OkHttp e serializzazione Moshi delle data class Kotlin.
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-moshi:2.11.0")
    implementation("com.squareup.moshi:moshi-kotlin:1.15.1")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // JUnit e strumenti di ispezione Compose: test/debug non vengono aggiunti alla variante release.
    testImplementation("junit:junit:4.13.2")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
    // Infrastruttura dei Worker predisposti, distinta dagli allarmi Android per i promemoria attuali.

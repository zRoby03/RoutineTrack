// Repository da cui Gradle risolve i plugin, separati dalle librerie usate a runtime dall'app.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    // Resolver delle toolchain Java, utile per trovare/scaricare un JDK compatibile con la build.
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}

// Centralizza le sorgenti delle dipendenze e rifiuta repository dichiarati nei singoli moduli.
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

// Nome del progetto aperto in Android Studio e unico modulo applicativo incluso nella build.
rootProject.name = "RoutineTrack"
include(":app")


package com.example.routinetrack

import android.app.Application
import com.example.routinetrack.data.AppContainer

// Istanza di processo dichiarata nel Manifest; mantiene le dipendenze condivise tra le schermate.
class RoutineTrackApplication : Application() {
    // lateinit rinvia l'inizializzazione a onCreate; private set impedisce sostituzioni dall'esterno.
    lateinit var container: AppContainer
        private set

    // Android crea il contenitore una volta per ciascun processo dell'app.
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

package com.example.routinetrack

import androidx.compose.runtime.Composable
import com.example.routinetrack.domain.model.AppThemeMode
import com.example.routinetrack.navigation.RoutineTrackNavigation

// Radice della View: inoltra il tema corrente e le callback alla navigazione, senza gestire dati.
// Le funzioni ricevute restituiscono Unit, cioe non producono un valore applicativo.
@Composable
fun RoutineTrackApp(
    // Modalita letta dall'Activity; la UI non mantiene una seconda copia del tema.
    currentThemeMode: AppThemeMode,
    // Evento verso il proprietario dello stato quando l'utente seleziona un tema.
    onThemeModeChanged: (AppThemeMode) -> Unit,
    // Comando senza parametri per applicare l'icona associata al tema salvato.
    onLauncherIconApply: () -> Unit
) {
    RoutineTrackNavigation(
        currentThemeMode = currentThemeMode,
        onThemeModeChanged = onThemeModeChanged,
        onLauncherIconApply = onLauncherIconApply
    )
}

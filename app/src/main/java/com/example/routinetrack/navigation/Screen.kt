package com.example.routinetrack.navigation

// Gerarchia chiusa delle destinazioni: route identifica il percorso, title il nome leggibile.
// Ogni object rappresenta una destinazione unica; sealed limita le sottoclassi note nel progetto.
sealed class Screen(val route: String, val title: String) {
    // Accesso e registrazione non richiedono una sessione locale attiva.
    object Login : Screen("login", "Accedi")
    object Register : Screen("register", "Registrati")
    object Home : Screen("home", "Oggi")
    // La stessa route supporta creazione senza parametro e modifica con id di una riga Room.
    object AddHabit : Screen("add_habit?habitId={habitId}", "Aggiungi") {
        // Percorso concreto senza segnaposto, usato dal pulsante della barra inferiore.
        const val baseRoute = "add_habit"
        // Costruisce il percorso effettivo mantenendo opzionale l'argomento di modifica.
        fun createRoute(habitId: Long? = null): String {
            return if (habitId == null) baseRoute else "$baseRoute?habitId=$habitId"
        }
    }
    object HabitDetail : Screen("habit_detail/{habitId}", "Dettaglio") {
        // Interpolazione Kotlin: inserisce l'id nel segmento richiesto dal NavHost.
        fun createRoute(habitId: Long): String = "habit_detail/$habitId"
    }
    // Destinazioni del riepilogo e dell'account, prive di argomenti di percorso.
    object Stats : Screen("stats", "Statistiche")
    object Settings : Screen("settings", "Impostazioni")
}

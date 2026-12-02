package com.example.routinetrack.domain.model

// Tipi selezionabili nell'editor; label rappresenta il nome leggibile della variante.
// BOOLEAN usa un check, NUMERIC confronta una quantita con un obiettivo.
enum class HabitType(val label: String) {
    BOOLEAN("Sì/No"),
    NUMERIC("Numerica")
}

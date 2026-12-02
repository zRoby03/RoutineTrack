package com.example.routinetrack.domain.model

// Categorie chiuse del dominio: label per la UI, icon come identificatore descrittivo dell'icona.
// I nomi delle costanti sono persistiti nelle Entity e nel campo emoji dei DTO di sincronizzazione.
enum class HabitCategory(val label: String, val icon: String) {
    HEALTH("Salute", "favorite"),
    FITNESS("Allenamento", "fitness"),
    STUDY("Studio", "school"),
    MINDFULNESS("Mente", "spa"),
    WATER("Acqua", "water"),
    OTHER("Altro", "star")
}

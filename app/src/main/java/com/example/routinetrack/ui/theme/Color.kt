package com.example.routinetrack.ui.theme

import androidx.compose.ui.graphics.Color

// Palette condivisa del tema chiaro; 0xFF indica opacita completa nel valore ARGB.
val WarmBackground = Color(0xFFFAF8F1)
// Superficie delle card e due intensita del colore kaki principale.
val RoutineSurface = Color(0xFFFFFFFF)
val KhakiPrimary = Color(0xFFC8B88A)
val KhakiPrimaryDark = Color(0xFF9F8F62)
// Gerarchia dei testi: principale per contenuti, secondario per dettagli e valori meno evidenti.
val RoutineTextPrimary = Color(0xFF2F2A1F)
val RoutineTextSecondary = Color(0xFF7A715F)
// Colori semantici per completamenti riusciti ed errori/cancellazioni.
val SageSuccess = Color(0xFF8FA58A)
val SoftRed = Color(0xFFB86B5F)

// Superfici attenuate, divisori e contenitori colorati del sistema Material.
val WarmSurfaceVariant = Color(0xFFF0EBDD)
val WarmDivider = Color(0xFFE7DFCF)
val KhakiSoft = Color(0xFFF1E9D4)
val SageSoft = Color(0xFFE6EDE2)
val RedSoft = Color(0xFFF2DEDA)

// Alias mantenuti per i componenti esistenti; alcuni riusano colori della palette attuale.
val PastelPink = RedSoft
val PastelGreen = SageSoft
val PastelBlue = Color(0xFFE8ECF4)
val PastelPurple = KhakiSoft
val PastelYellow = Color(0xFFFFF5D7)
val PastelCoral = Color(0xFFF5E1D7)
val SoftBackground = WarmBackground
val SoftSurface = RoutineSurface
val TextPrimary = RoutineTextPrimary
val TextSecondary = RoutineTextSecondary

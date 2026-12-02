package com.example.routinetrack

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.routinetrack.domain.model.AppThemeMode
import com.example.routinetrack.notification.NotificationHelper
import com.example.routinetrack.ui.theme.RoutineTrackTheme

// Unica Activity Android: ospita Compose e collega il tema globale alle preferenze persistenti.
// ComponentActivity fornisce ciclo di vita, stato salvato e integrazione con setContent.
class MainActivity : ComponentActivity() {
    // Android invoca onCreate alla creazione; Bundle? ammette null al primo avvio.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Registra il canale prima che un promemoria possa pubblicare notifiche.
        NotificationHelper.createNotificationChannel(this)

        // Da qui la View viene descritta da funzioni Compose, non da layout XML.
        setContent {
            // Il cast accede al contenitore condiviso creato dall'Application.
            val app = application as RoutineTrackApplication
            // remember conserva il riferimento durante le ricomposizioni della stessa composizione.
            val themePreferenceRepository = remember { app.container.themePreferenceRepository }
            // var indica uno stato modificabile; by delega lettura e scrittura allo stato Compose.
            // rememberSaveable ripristina il tema anche dopo una ricreazione con stato salvato.
            var themeMode by rememberSaveable {
                mutableStateOf(themePreferenceRepository.getThemeMode())
            }

            // Il valore osservabile invalida il tema e i suoi discendenti quando cambia.
            RoutineTrackTheme(themeMode = themeMode) {
                // val mantiene immutabile il riferimento locale ai colori della ricomposizione corrente.
                val backgroundColor = MaterialTheme.colorScheme.background
                // Le barre di sistema richiedono icone scure soltanto sul tema chiaro.
                val useDarkStatusIcons = themeMode == AppThemeMode.LIGHT
                // Esegue gli aggiornamenti Android dopo una ricomposizione completata con successo.
                SideEffect {
                    window.statusBarColor = backgroundColor.toArgbCompat()
                    window.navigationBarColor = backgroundColor.toArgbCompat()
                    WindowCompat.setDecorFitsSystemWindows(window, true)
                    WindowInsetsControllerCompat(window, window.decorView).apply {
                        isAppearanceLightStatusBars = useDarkStatusIcons
                        isAppearanceLightNavigationBars = useDarkStatusIcons
                    }
                }
                RoutineTrackApp(
                    currentThemeMode = themeMode,
                    // La lambda aggiorna UI e preferenza: non riavvia Activity e non cambia route.
                    onThemeModeChanged = { newThemeMode ->
                        themeMode = newThemeMode
                        themePreferenceRepository.saveThemeMode(newThemeMode)
                    },
                    // :: passa il riferimento al metodo; il cambio launcher resta un comando separato.
                    onLauncherIconApply = themePreferenceRepository::applySavedLauncherIcon
                )
            }
        }
    }

    // Extension privata: converte i canali Compose 0..1 nell'intero ARGB richiesto da Android.
    private fun androidx.compose.ui.graphics.Color.toArgbCompat(): Int {
        return Color.argb(
            (alpha * 255).toInt(),
            (red * 255).toInt(),
            (green * 255).toInt(),
            (blue * 255).toInt()
        )
    }
}

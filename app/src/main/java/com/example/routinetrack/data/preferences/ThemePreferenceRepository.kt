package com.example.routinetrack.data.preferences

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.routinetrack.domain.model.AppThemeMode

// Persiste il tema e applica il launcher tramite alias gia dichiarati nel Manifest.
class ThemePreferenceRepository(context: Context) {
    // Il contesto di applicazione evita riferimenti a una Activity non piu visibile.
    private val appContext = context.applicationContext
    // Archivio privato di piccole preferenze chiave/valore, senza dati delle abitudini.
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Legge la scelta e usa il ripiego chiaro definito dall'enum quando la preferenza manca.
    fun getThemeMode(): AppThemeMode {
        return AppThemeMode.fromStorage(prefs.getString(KEY_THEME_MODE, null))
    }

    // Salva soltanto la preferenza; apply aggiorna la memoria e persiste su disco in modo asincrono.
    fun saveThemeMode(mode: AppThemeMode) {
        prefs.edit()
            .putString(KEY_THEME_MODE, mode.storageValue)
            .apply()
    }

    // Comando esplicito della schermata Account: non viene eseguito ad ogni cambio del tema Compose.
    fun applySavedLauncherIcon() {
        applyLauncherIcon(getThemeMode())
    }

    // Abilita l'alias scelto prima di disabilitare l'altro, mantenendo un ingresso launcher attivo.
    private fun applyLauncherIcon(mode: AppThemeMode) {
        // Servizio Android e nomi completi dei due componenti da aggiornare.
        val packageManager = appContext.packageManager
        val selectedAlias = mode.aliasClassName()
        val disabledAlias = if (mode == AppThemeMode.LIGHT) {
            AppThemeMode.DARK.aliasClassName()
        } else {
            AppThemeMode.LIGHT.aliasClassName()
        }

        setAliasState(
            packageManager = packageManager,
            aliasClassName = selectedAlias,
            enabledState = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        )
        setAliasState(
            packageManager = packageManager,
            aliasClassName = disabledAlias,
            enabledState = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        )
    }

    // Richiede al PackageManager una modifica del componente senza chiedere di terminare il processo.
    // runCatching trattiene eventuali errori; questa funzione non li espone alla UI.
    private fun setAliasState(
        packageManager: PackageManager,
        aliasClassName: String,
        enabledState: Int
    ) {
        runCatching {
            packageManager.setComponentEnabledSetting(
                ComponentName(appContext.packageName, aliasClassName),
                enabledState,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    // Extension privata: traduce una variante del tema nel nome dell'activity-alias corrispondente.
    private fun AppThemeMode.aliasClassName(): String {
        return when (this) {
            AppThemeMode.LIGHT -> "${appContext.packageName}.MainActivityLightAlias"
            AppThemeMode.DARK -> "${appContext.packageName}.MainActivityDarkAlias"
        }
    }

    // Nomi interni dell'archivio e della chiave persistente; non sono credenziali.
    private companion object {
        const val PREFS_NAME = "routine_theme_preferences"
        const val KEY_THEME_MODE = "theme_mode"
    }
}

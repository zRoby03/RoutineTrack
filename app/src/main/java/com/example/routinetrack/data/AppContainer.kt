package com.example.routinetrack.data

import android.content.Context
import com.example.routinetrack.data.local.RoutineTrackDatabase
import com.example.routinetrack.data.preferences.ThemePreferenceRepository
import com.example.routinetrack.data.remote.RetrofitClient
import com.example.routinetrack.data.repository.AuthRepository
import com.example.routinetrack.data.repository.HabitRepository
import com.example.routinetrack.data.repository.SyncRepository
import com.example.routinetrack.data.repository.StatsRepository
import com.example.routinetrack.data.session.SessionManager
import com.example.routinetrack.notification.ReminderScheduler
import com.example.routinetrack.sync.SyncManager

// Dependency injection manuale: costruisce e condivide Repository, DAO e servizi Android.
// context arriva dall'Application, evitando di trattenere una Activity oltre il suo ciclo di vita.
class AppContainer(context: Context) {
    // Singleton Room: i DAO derivati usano tutti lo stesso database locale.
    private val database = RoutineTrackDatabase.getDatabase(context)
    // Implementazione dell'interfaccia HTTP generata da Retrofit.
    private val apiService = RetrofitClient.create()
    // Adattatore Android per programmare o cancellare gli allarmi delle abitudini.
    private val reminderScheduler = ReminderScheduler(context)
    // Gestisce identita locale e token cifrato, condivisi da autenticazione e sync.
    private val sessionManager = SessionManager(context)

    // Preferenze del tema e selezione degli activity-alias del launcher.
    val themePreferenceRepository = ThemePreferenceRepository(context)

    // Login/registrazione: API remote, utente Room e sessione persistente.
    val authRepository = AuthRepository(
        apiService = apiService,
        userDao = database.userDao(),
        sessionManager = sessionManager
    )

    // CRUD e progressi: la UI passa dai ViewModel a questo Repository, mai direttamente ai DAO.
    val habitRepository = HabitRepository(
        habitDao = database.habitDao(),
        completionDao = database.habitCompletionDao(),
        userDao = database.userDao(),
        reminderScheduler = reminderScheduler
    )

    // Combina i flussi Room con i casi d'uso per produrre statistiche osservabili.
    val statsRepository = StatsRepository(
        habitDao = database.habitDao(),
        completionDao = database.habitCompletionDao(),
        userDao = database.userDao()
    )

    // Coordina DTO HTTP, modifiche pendenti Room e credenziali dell'utente attivo.
    val syncRepository = SyncRepository(
        apiService = apiService,
        habitDao = database.habitDao(),
        completionDao = database.habitCompletionDao(),
        userDao = database.userDao(),
        sessionManager = sessionManager
    )

    // Espone i comandi di sync e la predisposizione a un lavoro WorkManager.
    val syncManager = SyncManager(
        context = context,
        syncRepository = syncRepository
    )
}

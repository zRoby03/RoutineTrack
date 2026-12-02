package com.example.routinetrack.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.routinetrack.RoutineTrackApplication
import com.example.routinetrack.domain.model.AppThemeMode
import com.example.routinetrack.ui.components.BottomNavigationBar
import com.example.routinetrack.ui.screens.addhabit.AddHabitScreen
import com.example.routinetrack.ui.screens.addhabit.AddHabitViewModel
import com.example.routinetrack.ui.screens.auth.AuthViewModel
import com.example.routinetrack.ui.screens.auth.LoginScreen
import com.example.routinetrack.ui.screens.auth.RegisterScreen
import com.example.routinetrack.ui.screens.detail.HabitDetailScreen
import com.example.routinetrack.ui.screens.detail.HabitDetailViewModel
import com.example.routinetrack.ui.screens.home.HomeScreen
import com.example.routinetrack.ui.screens.home.HomeViewModel
import com.example.routinetrack.ui.screens.settings.SettingsScreen
import com.example.routinetrack.ui.screens.settings.SettingsViewModel
import com.example.routinetrack.ui.screens.stats.StatsScreen
import com.example.routinetrack.ui.screens.stats.StatsViewModel

// Grafo della View: associa route e argomenti alle schermate e costruisce i loro ViewModel.
// Riceve dall'Activity lo stato del tema e le callback; non contiene SQL o richieste Retrofit.
@Composable
fun RoutineTrackNavigation(
    currentThemeMode: AppThemeMode,
    onThemeModeChanged: (AppThemeMode) -> Unit,
    onLauncherIconApply: () -> Unit
) {
    // Controller ricordato da Compose: mantiene lo stack delle destinazioni di navigazione.
    val navController = rememberNavController()
    // Dipendenze condivise del processo, senza costruire un Repository per ogni ricomposizione.
    val app = LocalContext.current.applicationContext as RoutineTrackApplication
    val container = remember { app.container }
    // L'entry osservabile fa aggiornare barra e controlli di accesso al cambiare della schermata.
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // Raccolta lifecycle-aware: prima dell'emissione Room il valore iniziale rimane null.
    val loggedUser by container.authRepository.loggedUser.collectAsStateWithLifecycle(initialValue = null)
    // Route che mostrano la barra principale; il dettaglio non appartiene a questo insieme.
    val mainRoutes = setOf(
        Screen.Home.route,
        Screen.AddHabit.route,
        Screen.Stats.route,
        Screen.Settings.route
    )
    // Schermate raggiungibili senza account, distinte dalle destinazioni principali.
    val authRoutes = setOf(Screen.Login.route, Screen.Register.route)

    // Effetto riavviato se cambiano identita o route: reindirizza in base allo stato locale di accesso.
    LaunchedEffect(loggedUser, currentRoute) {
        if (loggedUser != null && currentRoute in authRoutes) {
            navController.navigate(Screen.Home.route) {
                popUpTo(Screen.Login.route) { inclusive = true }
                launchSingleTop = true
            }
        }
        if (loggedUser == null && currentRoute != null && currentRoute !in authRoutes) {
            navController.navigate(Screen.Login.route) {
                popUpTo(0)
                launchSingleTop = true
            }
        }
    }

    // Struttura Material: sfondo, barra inferiore e area contenuto con padding calcolato.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (currentRoute in mainRoutes) {
                BottomNavigationBar(navController = navController)
            }
        },
        floatingActionButton = { }
    ) { innerPadding ->
        // Box applica gli inset dello Scaffold per non sovrapporre schermata e barra inferiore.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Le dichiarazioni composable costruiscono il contenuto della route selezionata.
            NavHost(
                navController = navController,
                startDestination = Screen.Login.route,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(Screen.Login.route) {
                    // viewModel() lega l'istanza alla entry di navigazione, con dipendenze dalla factory.
                    val authViewModel: AuthViewModel = viewModel(
                        factory = AuthViewModel.factory(container.authRepository)
                    )
                    LoginScreen(
                        viewModel = authViewModel,
                        onLoginSuccess = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Login.route) { inclusive = true }
                            }
                        },
                        onRegisterClick = { navController.navigate(Screen.Register.route) }
                    )
                }
                composable(Screen.Register.route) {
                    // L'entry di registrazione possiede uno stato del form distinto da quello di login.
                    val authViewModel: AuthViewModel = viewModel(
                        factory = AuthViewModel.factory(container.authRepository)
                    )
                    RegisterScreen(
                        viewModel = authViewModel,
                        onRegisterSuccess = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Login.route) { inclusive = true }
                            }
                        },
                        onLoginClick = { navController.popBackStack() }
                    )
                }
                composable(Screen.Home.route) {
                    // La Home osserva Room tramite il Repository; il tap apre il dettaglio per id locale.
                    val homeViewModel: HomeViewModel = viewModel(
                        factory = HomeViewModel.factory(container.habitRepository)
                    )
                    HomeScreen(
                        viewModel = homeViewModel,
                        onHabitClick = { habitId ->
                            navController.navigate(Screen.HabitDetail.createRoute(habitId))
                        }
                    )
                }
                // L'editor unico serve sia alla creazione sia alla modifica tramite habitId opzionale.
                composable(
                    route = Screen.AddHabit.route,
                    arguments = listOf(
                        navArgument("habitId") {
                            type = NavType.LongType
                            defaultValue = -1L
                        }
                    )
                ) { entry ->
                    // -1 rappresenta la creazione; takeIf converte quel caso in un valore nullable.
                    val habitId = entry.arguments?.getLong("habitId")?.takeIf { it > 0 }
                    val addHabitViewModel: AddHabitViewModel = viewModel(
                        key = "add_habit_${habitId ?: "new"}",
                        factory = AddHabitViewModel.factory(container.habitRepository, habitId)
                    )
                    AddHabitScreen(
                        viewModel = addHabitViewModel,
                        onBackClick = { navController.popBackStack() },
                        // Dopo il salvataggio torna alla Home evitando un duplicato in cima allo stack.
                        onSaved = {
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Home.route) { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                    )
                }
                // Il dettaglio richiede un id Long nel percorso, non nel body di una richiesta HTTP.
                composable(
                    route = Screen.HabitDetail.route,
                    arguments = listOf(navArgument("habitId") { type = NavType.LongType })
                ) { entry ->
                    val habitId = entry.arguments?.getLong("habitId") ?: return@composable
                    val detailViewModel: HabitDetailViewModel = viewModel(
                        key = "habit_detail_$habitId",
                        factory = HabitDetailViewModel.factory(
                            habitId = habitId,
                            habitRepository = container.habitRepository,
                            statsRepository = container.statsRepository
                        )
                    )
                    HabitDetailScreen(
                        viewModel = detailViewModel,
                        onBack = { navController.popBackStack() },
                        onEdit = { navController.navigate(Screen.AddHabit.createRoute(it)) }
                    )
                }
                composable(Screen.Stats.route) {
                    // Le statistiche vengono ricalcolate dai flussi del relativo Repository.
                    val statsViewModel: StatsViewModel = viewModel(
                        factory = StatsViewModel.factory(container.statsRepository)
                    )
                    StatsScreen(viewModel = statsViewModel)
                }
                composable(Screen.Settings.route) {
                    // Account riceve i comandi di tema, launcher, sync e logout attraverso callback.
                    val settingsViewModel: SettingsViewModel = viewModel(
                        factory = SettingsViewModel.factory(
                            authRepository = container.authRepository,
                            habitRepository = container.habitRepository,
                            syncRepository = container.syncRepository,
                            syncManager = container.syncManager
                        )
                    )
                    SettingsScreen(
                        viewModel = settingsViewModel,
                        currentThemeMode = currentThemeMode,
                        onThemeModeChanged = onThemeModeChanged,
                        onLauncherIconApply = onLauncherIconApply,
                        onLoggedOut = {
                            navController.navigate(Screen.Login.route) {
                                popUpTo(0)
                                launchSingleTop = true
                            }
                        }
                    )
                }
            }
        }
    }
}

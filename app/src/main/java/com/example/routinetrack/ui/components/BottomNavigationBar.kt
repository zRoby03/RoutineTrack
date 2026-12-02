package com.example.routinetrack.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.example.routinetrack.navigation.Screen

// Barra Material a quattro icone: osserva il NavController, non mantiene una route indipendente.
@Composable
fun RoutineBottomBar(navController: NavHostController) {
    // Destinazioni, descrizioni accessibili e ImageVector condivisi dalle voci della barra.
    val items = listOf(
        NavigationItem(Screen.Home.route, "Oggi", Icons.Default.Home),
        NavigationItem(Screen.AddHabit.baseRoute, "Aggiungi abitudine", Icons.Default.AddCircle),
        NavigationItem(Screen.Stats.route, "Statistiche", Icons.Default.BarChart),
        NavigationItem(Screen.Settings.route, "Account", Icons.Default.Settings)
    )
    // Compose si ricompone quando cambia la cima dello stack e aggiorna l'icona selezionata.
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // NavigationBar organizza gli elementi sul fondo; le etichette visive sono volutamente assenti.
    NavigationBar(
        modifier = Modifier.height(76.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        items.forEach { item ->
            NavigationBarItem(
                selected = currentRoute == item.route ||
                    (item.route == Screen.AddHabit.baseRoute && currentRoute == Screen.AddHabit.route),
                onClick = {
                    // Evita duplicati e salva/ripristina lo stato delle destinazioni principali.
                    navController.navigate(item.route) {
                        launchSingleTop = true
                        restoreState = true
                        popUpTo(Screen.Home.route) {
                            saveState = true
                        }
                    }
                },
                icon = {
                    Icon(imageVector = item.icon, contentDescription = item.title)
                },
                label = null,
                alwaysShowLabel = false,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

// Wrapper compatibile con il nome usato dal grafo; delega alla barra concreta senza altro stato.
@Composable
fun BottomNavigationBar(navController: NavHostController) {
    RoutineBottomBar(navController = navController)
}

// Configurazione privata di una voce: percorso, testo per accessibilita e icona vettoriale Material.
private data class NavigationItem(
    val route: String,
    val title: String,
    val icon: ImageVector
)

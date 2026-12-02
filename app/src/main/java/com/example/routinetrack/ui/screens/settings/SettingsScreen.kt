package com.example.routinetrack.ui.screens.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.routinetrack.R
import com.example.routinetrack.domain.model.AppThemeMode
import com.example.routinetrack.ui.components.PrimaryKhakiButton
import com.example.routinetrack.ui.components.SettingsGroup
import com.example.routinetrack.ui.components.SettingsRow
import com.example.routinetrack.ui.components.SmallStatusPill

// View dell'account: mostra identita/conteggi e delega sync/logout al ViewModel, tema/launcher all'Activity.
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    currentThemeMode: AppThemeMode,
    onThemeModeChanged: (AppThemeMode) -> Unit,
    onLauncherIconApply: () -> Unit,
    onLoggedOut: () -> Unit
) {
    // Stato osservato con Lifecycle; ogni emissione aggiorna etichette, esito e abilitazione dei comandi.
    val state = viewModel.uiState.collectAsStateWithLifecycle().value

    // Gruppi riutilizzabili in una lista scorrevole, senza richieste HTTP durante il rendering.
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(top = 26.dp, bottom = 28.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Catena nullable: iniziale del nome, altrimenti dell'email, infine una lettera predefinita.
                ProfileAvatar(
                    fallbackInitial = state.user?.displayName?.take(1)?.uppercase()
                        ?: state.user?.email?.take(1)?.uppercase()
                        ?: "R"
                )
                androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.user?.displayName ?: "RoutineTrack",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = state.user?.email ?: "Accedi per sincronizzare le tue routine",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SmallStatusPill(
                        text = habitCountLabel(state.counts.activeHabits),
                        color = MaterialTheme.colorScheme.primaryContainer
                    )
                }
            }
        }
        item {
            // Le opzioni sono controllate dallo stato globale ricevuto, non da un secondo tema locale.
            SettingsGroup(title = "Tema") {
                Text(
                    text = "Scegli l'aspetto globale dell'app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ThemeIconOption(
                        modifier = Modifier.weight(1f),
                        label = AppThemeMode.LIGHT.label,
                        imageRes = R.drawable.icon_light,
                        selected = currentThemeMode == AppThemeMode.LIGHT,
                        onClick = { onThemeModeChanged(AppThemeMode.LIGHT) }
                    )
                    ThemeIconOption(
                        modifier = Modifier.weight(1f),
                        label = AppThemeMode.DARK.label,
                        imageRes = R.drawable.icon_dark,
                        selected = currentThemeMode == AppThemeMode.DARK,
                        onClick = { onThemeModeChanged(AppThemeMode.DARK) }
                    )
                }
                PrimaryKhakiButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = "Aggiorna icona app",
                    // Operazione distinta dal cambio dei colori Compose, applica gli alias del Manifest.
                    onClick = onLauncherIconApply
                )
            }
        }
        item {
            // Conteggi arrivano da Room; i due comandi avviano coroutine nel ViewModel, non nella View.
            SettingsGroup(title = "Dati e sincronizzazione") {
                SettingsRow(title = "Ultima sincronizzazione", value = state.lastSyncLabel)
                SettingsRow(title = "Elementi da sincronizzare", value = state.counts.unsyncedItems.toString())
                state.message?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                PrimaryKhakiButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSyncing,
                    text = if (state.isSyncing) "Sincronizzo..." else "Sincronizza ora",
                    onClick = viewModel::syncNow,
                    leadingIcon = {
                        Icon(Icons.Default.Sync, contentDescription = null)
                    }
                )
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isSyncing,
                    onClick = viewModel::restoreFromCloud
                ) {
                    Text("Ripristina dal cloud")
                }
            }
        }
        item {
            // Il callback di navigazione viene invocato dal ViewModel dopo la pulizia della sessione.
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.logout(onLoggedOut) }
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Text("Esci")
            }
        }
    }
}

// Avatar testuale con iniziale ricevuta: non include selezione foto o caricamenti dal cloud.
@Composable
private fun ProfileAvatar(
    fallbackInitial: String
) {
    Box(
        modifier = Modifier
            .size(82.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = fallbackInitial,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

// Anteprima selezionabile del tema: risorsa bitmap locale, etichetta e bordo derivato da selected.
@Composable
private fun ThemeIconOption(
    label: String,
    imageRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Un colore di bordo diverso comunica selezione senza mantenere stato interno al componente.
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    }

    androidx.compose.foundation.layout.Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.background)
            .border(2.dp, borderColor, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // painterResource carica la risorsa compilata R.drawable, non un'immagine richiesta via Internet.
        Image(
            painter = painterResource(id = imageRes),
            contentDescription = label,
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(22.dp)),
            contentScale = ContentScale.Crop
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
        if (selected) {
            SmallStatusPill(text = "Selezionato")
        }
    }
}

// Etichetta del numero di abitudini attive, con forma italiana singolare o plurale.
private fun habitCountLabel(count: Int): String {
    return if (count == 1) "1 abitudine" else "$count abitudini"
}

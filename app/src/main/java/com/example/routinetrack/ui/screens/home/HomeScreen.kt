package com.example.routinetrack.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.routinetrack.domain.model.HabitType
import com.example.routinetrack.domain.model.HabitUnit
import com.example.routinetrack.ui.components.EmptyState
import com.example.routinetrack.ui.components.RoutineHabitCard
import com.example.routinetrack.ui.components.WeekCalendarBar
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// View della Home: osserva uiState e inoltra gli eventi al ViewModel o alla navigazione ricevuta.
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onHabitClick: (Long) -> Unit
) {
    // La raccolta segue il Lifecycle: le emissioni aggiornano la composizione quando la UI e attiva.
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    // Formato italiano del giorno selezionato e unico stato locale del dialogo manuale aperto.
    val formatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALIAN)
    // remember sopravvive alle ricomposizioni, non garantisce il ripristino di questo oggetto alla rotazione.
    var manualProgressItem by remember { mutableStateOf<HabitTodayItem?>(null) }

    // ?.let rende il dialogo presente soltanto per una card selezionata con pressione lunga.
    manualProgressItem?.let { item ->
        ManualProgressDialog(
            item = item,
            onDismiss = { manualProgressItem = null },
            onConfirm = { value ->
                viewModel.setManualProgress(item, value)
                manualProgressItem = null
            }
        )
    }

    // LazyColumn compone gli elementi necessari a una lista scorrevole, con sezioni item e card items.
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(top = 22.dp, bottom = 28.dp)
    ) {
        item {
            // Box centra il titolo mentre i successivi item ospitano navigatore e selettore settimanale.
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Oggi",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        item {
            WeekNavigator(
                selectedDate = state.selectedDate,
                formatter = formatter,
                onPreviousWeek = viewModel::previousWeek,
                onNextWeek = viewModel::nextWeek
            )
        }
        item {
            WeekCalendarBar(
                selectedDate = state.selectedDate,
                onDateSelected = viewModel::selectDate
            )
        }
        state.errorMessage?.let { message ->
            item {
                Text(text = message, color = MaterialTheme.colorScheme.error)
            }
        }
        if (state.items.isEmpty()) {
            item {
                EmptyState(
                    title = "Nessuna abitudine per oggi",
                    message = "Premi + per creare la prima routine della giornata."
                )
            }
        } else {
            // La chiave locale stabile aiuta Compose a identificare la stessa abitudine fra aggiornamenti.
            items(state.items, key = { it.habit.id }) { item ->
                RoutineHabitCard(
                    habit = item.habit,
                    progressValue = item.progressValue,
                    completed = item.completed,
                    currentStreak = item.currentStreak,
                    onClick = { onHabitClick(item.habit.id) },
                    // Ogni callback cattura la card; la UI non scrive direttamente su Room o su Retrofit.
                    onToggleComplete = { viewModel.toggleComplete(item) },
                    onIncrementProgress = { viewModel.incrementProgress(item) },
                    onDecrementProgress = { viewModel.decrementProgress(item) },
                    onManualProgressRequest = { manualProgressItem = item }
                )
            }
        }
    }
}

// Sceglie il dialogo dal tipo/unita della card; onConfirm riceve un valore assoluto come Double.
@Composable
private fun ManualProgressDialog(
    item: HabitTodayItem,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    // Unita leggibile, classificazione Tempo e obiettivo con ripiego per dati mancanti.
    val unit = HabitUnit.displayLabel(item.habit.unit)
    val isTime = HabitUnit.fromLabel(item.habit.unit) == HabitUnit.TIME
    val target = item.habit.targetValue ?: 1.0

    if (item.habit.type != HabitType.NUMERIC) return

    if (isTime) {
        TimeProgressDialogContent(
            currentSeconds = item.progressValue.toInt().coerceAtLeast(0),
            targetSeconds = target.toInt().coerceAtLeast(0),
            onDismiss = onDismiss,
            onConfirm = onConfirm
        )
    } else {
        NumberProgressDialogContent(
            unit = unit,
            currentValue = item.progressValue.toInt().coerceAtLeast(0),
            targetValue = target.toInt().coerceAtLeast(0),
            onDismiss = onDismiss,
            onConfirm = onConfirm
        )
    }
}

// Input intero per il progresso: mostra soglia/unita e abilita il salvataggio solo con un valore valido.
@Composable
private fun NumberProgressDialogContent(
    unit: String,
    currentValue: Int,
    targetValue: Int,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    // Stato locale salvabile della digitazione; la chiave currentValue reinizializza il dialogo se cambia.
    var input by rememberSaveable(currentValue) { mutableStateOf(currentValue.takeIf { it > 0 }?.toString().orEmpty()) }
    // toIntOrNull rende esplicito il fallimento di conversione invece di lanciare un'eccezione.
    val parsedValue = input.toIntOrNull()
    // Etichetta di ripiego per un'unita assente, senza cambiare i dati salvati dell'abitudine.
    val cleanedUnit = unit.takeIf { it.isNotBlank() } ?: "valore"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Inserisci progresso") },
        text = {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Obiettivo: $targetValue $cleanedUnit",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { value ->
                        // Filtra caratteri non numerici e limita a nove cifre: non interpreta segni o decimali.
                        input = value.filter { it.isDigit() }.take(9)
                    },
                    label = { Text("Progresso") },
                    suffix = { Text(cleanedUnit) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = input.isNotBlank() && parsedValue == null
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsedValue != null && parsedValue >= 0,
                onClick = { onConfirm((parsedValue ?: 0).toDouble()) }
            ) {
                Text("Salva")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla")
            }
        }
    )
}

// Dialogo del tempo: mantiene tre campi testuali locali e conferma un totale espresso in secondi.
@Composable
private fun TimeProgressDialogContent(
    currentSeconds: Int,
    targetSeconds: Int,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    // Divisione intera e modulo precompilano ore/minuti/secondi dal progresso corrente.
    var hours by rememberSaveable(currentSeconds) { mutableStateOf((currentSeconds / 3600).toString()) }
    var minutes by rememberSaveable(currentSeconds) { mutableStateOf(((currentSeconds % 3600) / 60).toString()) }
    var seconds by rememberSaveable(currentSeconds) { mutableStateOf((currentSeconds % 60).toString()) }
    // Conversioni nullable e vincolo civile 0..59 per minuti e secondi controllano il pulsante Salva.
    val parsedHours = hours.toIntOrNull()
    val parsedMinutes = minutes.toIntOrNull()
    val parsedSeconds = seconds.toIntOrNull()
    val valid = parsedHours != null &&
        parsedHours >= 0 &&
        parsedMinutes != null &&
        parsedMinutes in 0..59 &&
        parsedSeconds != null &&
        parsedSeconds in 0..59

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Inserisci progresso") },
        text = {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Obiettivo: ${formatDuration(targetSeconds)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimePartField(
                        modifier = Modifier.weight(1f),
                        label = "Ore",
                        value = hours,
                        onValueChange = { hours = it.filter(Char::isDigit).take(3) }
                    )
                    TimePartField(
                        modifier = Modifier.weight(1f),
                        label = "Min",
                        value = minutes,
                        onValueChange = { minutes = it.filter(Char::isDigit).take(2) },
                        isError = parsedMinutes != null && parsedMinutes !in 0..59
                    )
                    TimePartField(
                        modifier = Modifier.weight(1f),
                        label = "Sec",
                        value = seconds,
                        onValueChange = { seconds = it.filter(Char::isDigit).take(2) },
                        isError = parsedSeconds != null && parsedSeconds !in 0..59
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    // Le componenti valide sono sommate nel formato numerico usato dal Repository.
                    val total = ((parsedHours ?: 0) * 3600) +
                        ((parsedMinutes ?: 0) * 60) +
                        (parsedSeconds ?: 0)
                    onConfirm(total.toDouble())
                }
            ) {
                Text("Salva")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla")
            }
        }
    )
}

// Campo controllato dal dialogo: value/onValueChange realizzano state hoisting e isError evidenzia il limite.
@Composable
private fun TimePartField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false
) {
    OutlinedTextField(
        modifier = modifier,
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = isError
    )
}

// Riga del calendario: mostra la data ricevuta e passa alle callback i tap sulle due frecce.
@Composable
private fun WeekNavigator(
    selectedDate: LocalDate,
    formatter: DateTimeFormatter,
    onPreviousWeek: () -> Unit,
    onNextWeek: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onPreviousWeek) {
            Icon(Icons.Default.ChevronLeft, contentDescription = "Settimana precedente")
        }
        Text(
            text = selectedDate.format(formatter).replaceFirstChar { it.titlecase(Locale.ITALIAN) },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        IconButton(onClick = onNextWeek) {
            Icon(Icons.Default.ChevronRight, contentDescription = "Settimana successiva")
        }
    }
}

// Formatta una durata non negativa come ore totali, minuti e secondi, senza usare un orario del giorno.
private fun formatDuration(totalSeconds: Int): String {
    val safeSeconds = totalSeconds.coerceAtLeast(0)
    val hours = safeSeconds / 3600
    val minutes = (safeSeconds % 3600) / 60
    val seconds = safeSeconds % 60
    return "${hours.twoDigits()}:${minutes.twoDigits()}:${seconds.twoDigits()}"
}

// Padding per le componenti della durata, condiviso dalle interpolazioni private del file.
private fun Int.twoDigits(): String = toString().padStart(2, '0')

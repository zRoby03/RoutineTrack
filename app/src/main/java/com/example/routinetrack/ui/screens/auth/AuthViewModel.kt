package com.example.routinetrack.ui.screens.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.routinetrack.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Snapshot in memoria del form login/registrazione; le password non vengono salvate in Room.
data class AuthUiState(
    // Nome opzionale della registrazione e credenziali digitabili dall'utente.
    val displayName: String = "",
    val email: String = "",
    val password: String = "",
    // Conferma usata solo dalla validazione locale, non inviata al backend.
    val confirmPassword: String = "",
    // Caricamento disabilita il pulsante, isLoggedIn guida la callback di navigazione della View.
    val isLoading: Boolean = false,
    val isLoggedIn: Boolean = false,
    // null nasconde il messaggio, una stringa lo rende visibile sotto i campi.
    val errorMessage: String? = null
)

// Gestisce gli eventi del form e delega rete/sessione ad AuthRepository nel livello Model.
class AuthViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {
    // Solo il ViewModel puo scrivere il MutableStateFlow; asStateFlow espone una vista di sola lettura.
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    // Aggiorna il nome della bozza e rimuove un precedente messaggio di errore.
    fun updateDisplayName(value: String) {
        _uiState.update { it.copy(displayName = value, errorMessage = null) }
    }

    // Evento onValueChange del campo email, senza inviare richieste durante la digitazione.
    fun updateEmail(value: String) {
        _uiState.update { it.copy(email = value, errorMessage = null) }
    }

    // Mantiene la password nel solo stato del form fino alla richiesta di autenticazione.
    fun updatePassword(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    // Conferma locale separata dalla password che verra inviata al server.
    fun updateConfirmPassword(value: String) {
        _uiState.update { it.copy(confirmPassword = value, errorMessage = null) }
    }

    // Valida i campi minimi, poi avvia una coroutine che aggiorna caricamento, accesso ed errore.
    fun login() {
        // Snapshot coerente dei valori usati per questa richiesta, anche se il form viene poi modificato.
        val state = _uiState.value
        if (state.email.isBlank() || state.password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Inserisci email e password.") }
            return
        }
        if (!state.email.isValidEmail()) {
            _uiState.update { it.copy(errorMessage = "Inserisci un indirizzo email valido.") }
            return
        }

        // Lo scope viene annullato alla rimozione del ViewModel; Retrofit sospende durante l'attesa HTTP.
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = authRepository.login(state.email, state.password)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLoggedIn = result.isSuccess,
                    errorMessage = result.exceptionOrNull()
                        ?.toAuthMessage("Accesso non riuscito. Controlla i dati e riprova.")
                        ?: result.failureMessage("Accesso non riuscito. Controlla i dati e riprova.")
                )
            }
        }
    }

    // Controlla email, corrispondenza e lunghezza password prima di creare l'account sul server.
    fun register() {
        val state = _uiState.value
        if (state.email.isBlank() || state.password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Inserisci email e password.") }
            return
        }
        if (!state.email.isValidEmail()) {
            _uiState.update { it.copy(errorMessage = "Inserisci un indirizzo email valido.") }
            return
        }
        if (state.password != state.confirmPassword) {
            _uiState.update { it.copy(errorMessage = "Le password non coincidono.") }
            return
        }
        if (state.password.length < 8) {
            _uiState.update { it.copy(errorMessage = "La password deve avere almeno 8 caratteri.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            // Il Repository salva identita/sessione in caso di successo e normalizza le eccezioni.
            val result = authRepository.register(state.displayName, state.email, state.password)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLoggedIn = result.isSuccess,
                    errorMessage = result.exceptionOrNull()
                        ?.toAuthMessage("Registrazione non riuscita. Riprova più tardi.")
                        ?: result.failureMessage("Registrazione non riuscita. Riprova più tardi.")
                )
            }
        }
    }

    companion object {
        // Factory manuale per fornire il Repository al ViewModel creato dalla destinazione di navigazione.
        fun factory(authRepository: AuthRepository): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                // La factory implementa il metodo generico Android con il tipo concreto richiesto.
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AuthViewModel(authRepository) as T
                }
            }
        }
    }
}

// Controllo sintattico minimo del client: non verifica esistenza o proprieta della casella email.
private fun String.isValidEmail(): Boolean {
    // Testo senza spazi esterni e parte successiva alla chiocciola, vuota quando manca.
    val clean = trim()
    val domain = clean.substringAfter("@", missingDelimiterValue = "")
    return clean.contains("@") && "." in domain && clean.length >= 6
}

// Mantiene solo alcuni prefissi del messaggio Repository, altrimenti usa il ripiego ricevuto.
// La funzione non interpreta direttamente i codici HTTP e non inoltra tutti i messaggi disponibili.
private fun Throwable.toAuthMessage(fallback: String): String {
    val text = message.orEmpty()
    return when {
        text.startsWith("Email") -> text
        text.startsWith("Controlla") -> text
        text.startsWith("Connessione") -> text
        text.startsWith("Operazione") -> text
        else -> fallback
    }
}

// Star projection <*> accetta Result di qualunque tipo: qui interessa soltanto successo/fallimento.
private fun Result<*>.failureMessage(fallback: String): String? {
    return if (isFailure) fallback else null
}

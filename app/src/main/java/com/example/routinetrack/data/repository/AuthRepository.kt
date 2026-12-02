package com.example.routinetrack.data.repository

import com.example.routinetrack.data.local.dao.UserDao
import com.example.routinetrack.data.local.entity.UserEntity
import com.example.routinetrack.data.mapper.toDomain
import com.example.routinetrack.data.remote.ApiService
import com.example.routinetrack.data.remote.dto.LoginRequestDto
import com.example.routinetrack.data.remote.dto.RegisterRequestDto
import com.example.routinetrack.data.session.SessionManager
import com.example.routinetrack.data.session.UserSession
import com.example.routinetrack.domain.model.User
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import retrofit2.HttpException

// Ponte fra API di autenticazione, record Room dell'account attivo e sessione cifrata persistente.
class AuthRepository(
    // Interfaccia HTTP per le credenziali, DAO per la UI reattiva e archivio della sessione.
    private val apiService: ApiService,
    private val userDao: UserDao,
    private val sessionManager: SessionManager
) {
    // Flow pubblico in sola lettura; ?.toDomain mantiene null durante lo stato senza account.
    val loggedUser: Flow<User?> = userDao.getLoggedUser()
        .map { it?.toDomain() }

    // Invia le credenziali, salva l'identita locale e restituisce un dominio oppure un errore leggibile.
    // La coroutine chiamante e avviata da AuthViewModel; Retrofit e Room supportano la sospensione.
    suspend fun login(email: String, password: String): Result<User> {
        return runCatching {
            // La password vive nella richiesta: non viene inclusa nel record UserEntity.
            val response = apiService.login(LoginRequestDto(email.trim(), password))
            val user = UserEntity(
                id = 0,
                remoteId = response.userId,
                email = response.email,
                displayName = response.displayName,
                isLoggedIn = true
            )
            // Sostituisce solo l'account attivo, mantenendo i dati Room delle abitudini dei proprietari.
            userDao.clearUser()
            userDao.insertUser(user)
            // Il token restituito dal backend viene cifrato dal SessionManager prima della persistenza.
            sessionManager.saveSession(
                UserSession(
                    userId = response.userId,
                    email = response.email,
                    displayName = response.displayName,
                    token = response.token
                )
            )
            user.toDomain()
        }.mapAuthFailure(AuthAction.LOGIN)
    }

    // Crea l'account remoto e apre subito la sessione locale; il nome vuoto diventa null nel DTO.
    suspend fun register(displayName: String?, email: String, password: String): Result<User> {
        return runCatching {
            val response = apiService.register(
                RegisterRequestDto(
                    email = email.trim(),
                    password = password,
                    displayName = displayName?.trim()?.takeIf { it.isNotBlank() }
                )
            )
            // La risposta remota viene adattata al singolo account attivo salvato in Room.
            val user = UserEntity(
                id = 0,
                remoteId = response.userId,
                email = response.email,
                displayName = response.displayName,
                isLoggedIn = true
            )
            userDao.clearUser()
            userDao.insertUser(user)
            sessionManager.saveSession(
                UserSession(
                    userId = response.userId,
                    email = response.email,
                    displayName = response.displayName,
                    token = response.token
                )
            )
            user.toDomain()
        }.mapAuthFailure(AuthAction.REGISTER)
    }

    // Rimuove identita e credenziali locali; non elimina l'account o i dati sul server.
    suspend fun logout() {
        userDao.clearUser()
        sessionManager.logout()
    }

    // Extension generica: T conserva il tipo del risultato e fold separa successo da fallimento.
    private fun <T> Result<T>.mapAuthFailure(action: AuthAction): Result<T> {
        return fold(
            onSuccess = { Result.success(it) },
            onFailure = { Result.failure(IllegalStateException(it.toFriendlyAuthMessage(action), it)) }
        )
    }

    // Traduce eccezioni HTTP/rete in messaggi UI; is consente lo smart cast al tipo controllato.
    private fun Throwable.toFriendlyAuthMessage(action: AuthAction): String {
        return when {
            this is HttpException && code() == 401 && action == AuthAction.LOGIN ->
                "Email e/o password non corrette."
            this is HttpException && code() == 409 && action == AuthAction.REGISTER ->
                "Email già registrata. Prova ad accedere oppure usa un'altra email."
            this is HttpException && code() == 429 && action == AuthAction.LOGIN ->
                "Troppi tentativi di accesso. Attendi qualche minuto e riprova."
            this is HttpException && code() == 400 ->
                "Controlla i dati inseriti e riprova."
            this is HttpException ->
                "Operazione non riuscita. Riprova più tardi."
            this is IOException ->
                "Connessione non riuscita. Controlla la rete e riprova."
            else ->
                "Operazione account non riuscita. Riprova più tardi."
        }
    }

    // Contesto della richiesta: lo stesso codice HTTP puo richiedere messaggi diversi.
    private enum class AuthAction {
        LOGIN,
        REGISTER
    }
}

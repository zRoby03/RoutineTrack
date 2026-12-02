package com.example.routinetrack.data.remote

import com.example.routinetrack.data.remote.dto.AuthResponseDto
import com.example.routinetrack.data.remote.dto.LoginRequestDto
import com.example.routinetrack.data.remote.dto.RegisterRequestDto
import com.example.routinetrack.data.remote.dto.SyncRequestDto
import com.example.routinetrack.data.remote.dto.SyncResponseDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

// Retrofit genera questa interfaccia: ogni suspend sospende la coroutine in attesa della risposta.
// Moshi converte body JSON e DTO; errori HTTP non riusciti emergono come HttpException nei Repository.
interface ApiService {
    // GET di sola lettura: controlla il processo API, non la connessione TiDB verificata da /ready.
    @GET("health")
    suspend fun health(): Map<String, String>

    // POST con @Body serializzato: crea l'account remoto e restituisce identita e token firmato.
    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequestDto): AuthResponseDto

    // POST delle credenziali; il backend confronta l'hash, senza restituire la password.
    @POST("auth/login")
    suspend fun login(@Body request: LoginRequestDto): AuthResponseDto

    // Scarica lo stato remoto: @Path sostituisce userId nell'URL, @Header invia Bearer token.
    @GET("sync/{userId}")
    suspend fun getSyncData(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String
    ): SyncResponseDto

    // Invia modifiche e tombstone, poi riceve lo stato completo riconciliato dal server.
    // La cancellazione usa isDeleted nel JSON: non sono definiti endpoint PUT, PATCH o DELETE.
    @POST("sync/{userId}")
    suspend fun syncData(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
        @Body request: SyncRequestDto
    ): SyncResponseDto
}

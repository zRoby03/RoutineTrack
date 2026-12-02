package com.example.routinetrack.data.remote

import com.example.routinetrack.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

// object crea un singleton Kotlin per la configurazione HTTP, riutilizzato da AppContainer.
object RetrofitClient {
    // Costante generata da Gradle, configurabile con ROUTINETRACK_API_BASE_URL in fase di build.
    val DEFAULT_BASE_URL: String = BuildConfig.API_BASE_URL

    // Costruisce un servizio per baseUrl; non esegue ancora richieste e non intercetta gli errori.
    fun create(baseUrl: String = DEFAULT_BASE_URL): ApiService {
        // apply configura l'oggetto e lo restituisce; BASIC evita body e header nei log debug.
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }
        // OkHttp gestisce connessioni e timeout di rete distinti per connessione, lettura e scrittura.
        val client = OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        // L'adapter riflessivo legge i costruttori e i tipi nullable delle data class Kotlin.
        val moshi = Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()

        // Il converter associa JSON ai DTO; create genera l'implementazione di ApiService.
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(ApiService::class.java)
    }
}

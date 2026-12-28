package com.heider.aicreator

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

interface HeiderApiService {
    @GET("api/v1/health")
    suspend fun health(): HealthResponse

    @POST("api/v1/generar-dual")
    suspend fun generarDual(@Body req: DualGenerationRequest): DualStartResponse

    @GET("api/v1/jobs")
    suspend fun listarJobs(): JobsListResponse

    @GET("api/v1/jobs/{jobId}")
    suspend fun obtenerJob(@Path("jobId") jobId: String): JobDualState

    @DELETE("api/v1/jobs/{jobId}")
    suspend fun borrarJob(@Path("jobId") jobId: String): DeleteJobResponse
}

object ApiClient {
    fun normalizarBaseUrl(raw: String): String {
        var url = raw.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "http://$url"
        }
        return if (url.endsWith("/")) url else "$url/"
    }

    fun crear(baseUrlRaw: String, apiKey: String): HeiderApiService {
        val baseUrl = normalizarBaseUrl(baseUrlRaw)
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val builder = chain.request().newBuilder()
                if (apiKey.isNotBlank()) {
                    builder.addHeader("X-Heider-Key", apiKey.trim())
                }
                chain.proceed(builder.build())
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(HeiderApiService::class.java)
    }
}

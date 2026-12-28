package com.heider.aicreator

import com.google.gson.annotations.SerializedName

data class HealthResponse(
    val ok: Boolean = false,
    val modo: String = "",
    @SerializedName("engine_mode") val engineMode: String = "demo",
    @SerializedName("ffmpeg_ok") val ffmpegOk: Boolean = false
)

data class DualGenerationRequest(
    val prompt: String,
    val ratio: String = "9:16",
    @SerializedName("audio_modo") val audioModo: String = "ambiente",
    @SerializedName("estilo_natural") val estiloNatural: Boolean = true
)

data class DualStartResponse(
    @SerializedName("job_id") val jobId: String,
    val estado: String,
    val mensaje: String = ""
)

data class JobDualState(
    @SerializedName("job_id") val jobId: String,
    val prompt: String,
    val ratio: String = "9:16",
    @SerializedName("audio_modo") val audioModo: String = "ambiente",
    @SerializedName("estilo_natural") val estiloNatural: Boolean = true,
    val estado: String = "en_cola",
    @SerializedName("estado_texto") val estadoTexto: String = "En cola...",
    val progreso: Int = 0,
    @SerializedName("imagen_url") val imagenUrl: String? = null,
    @SerializedName("video_url") val videoUrl: String? = null,
    @SerializedName("error_msg") val errorMsg: String? = null,
    @SerializedName("engine_mode") val engineMode: String = "demo",
    @SerializedName("created_at") val createdAt: String = ""
) {
    val completado: Boolean get() = estado == "completado"
    val conError: Boolean get() = estado == "error"
}

data class JobsListResponse(
    val jobs: List<JobDualState> = emptyList()
)

data class DeleteJobResponse(
    val ok: Boolean = false
)

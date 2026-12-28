package com.heider.aicreator

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MainUiState(
    val serverUrl: String = "http://192.168.1.100:8000",
    val apiKey: String = "",
    val conectado: Boolean = false,
    val engineMode: String = "demo",
    val jobActual: JobDualState? = null,
    val historial: List<JobDualState> = emptyList(),
    val enviando: Boolean = false,
    val mensajeEstado: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = PreferencesStore(application)
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = store.settingsFlow.first()
            _uiState.update { it.copy(serverUrl = saved.serverUrl, apiKey = saved.apiKey) }
            probarConexionYCargar()
        }
    }

    private fun api(): HeiderApiService =
        ApiClient.crear(_uiState.value.serverUrl, _uiState.value.apiKey)

    fun urlCompleta(relativa: String): String {
        val base = ApiClient.normalizarBaseUrl(_uiState.value.serverUrl).trimEnd('/')
        val full = if (relativa.startsWith("http")) relativa else "$base$relativa"
        val key = _uiState.value.apiKey.trim()
        return if (key.isNotBlank() && !full.contains("k=")) {
            val sep = if (full.contains("?")) "&" else "?"
            "$full${sep}k=${Uri.encode(key)}"
        } else full
    }

    fun guardarConfiguracion(nuevaUrl: String, nuevaClave: String) {
        viewModelScope.launch {
            store.save(nuevaUrl, nuevaClave)
            _uiState.update {
                it.copy(serverUrl = nuevaUrl.trim(), apiKey = nuevaClave.trim(), mensajeEstado = null)
            }
            probarConexionYCargar()
        }
    }

    fun probarConexionYCargar() {
        viewModelScope.launch {
            try {
                val health = api().health()
                val lista = api().listarJobs().jobs
                _uiState.update { state ->
                    val actual = state.jobActual?.let { prev ->
                        lista.find { it.jobId == prev.jobId } ?: prev
                    } ?: lista.firstOrNull()
                    state.copy(
                        conectado = health.ok,
                        engineMode = health.engineMode,
                        historial = lista,
                        jobActual = actual,
                        mensajeEstado = if (health.ffmpegOk) null else "Aviso: FFmpeg no detectado en el servidor"
                    )
                }
                _uiState.value.jobActual?.let {
                    if (!it.completado && !it.conError) iniciarPolling(it.jobId)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        conectado = false,
                        mensajeEstado = "Sin conexión con el servidor (${e.message ?: "revisa la URL"})"
                    )
                }
            }
        }
    }

    fun generarDual(prompt: String, ratio: String, audioModo: String, estiloNatural: Boolean) {
        val limpio = prompt.trim()
        if (limpio.length < 3) {
            _uiState.update { it.copy(mensajeEstado = "Escribe una descripción más clara") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(enviando = true, mensajeEstado = null) }
            try {
                val resp = api().generarDual(
                    DualGenerationRequest(
                        prompt = limpio,
                        ratio = ratio,
                        audioModo = audioModo,
                        estiloNatural = estiloNatural
                    )
                )
                val jobInicial = JobDualState(
                    jobId = resp.jobId,
                    prompt = limpio,
                    ratio = ratio,
                    audioModo = audioModo,
                    estiloNatural = estiloNatural,
                    estado = "en_cola",
                    estadoTexto = "Iniciando generación dual...",
                    progreso = 5,
                    engineMode = _uiState.value.engineMode
                )
                _uiState.update {
                    it.copy(
                        conectado = true,
                        enviando = false,
                        jobActual = jobInicial,
                        historial = listOf(jobInicial) + it.historial.filterNot { h -> h.jobId == jobInicial.jobId }
                    )
                }
                iniciarPolling(resp.jobId)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        enviando = false,
                        conectado = false,
                        mensajeEstado = "No se pudo iniciar: ${e.message ?: "error de red"}"
                    )
                }
            }
        }
    }

    fun seleccionarJob(job: JobDualState) {
        _uiState.update { it.copy(jobActual = job) }
        if (!job.completado && !job.conError) {
            iniciarPolling(job.jobId)
        } else {
            pollingJob?.cancel()
        }
    }

    fun borrarJob(jobId: String) {
        viewModelScope.launch {
            try {
                api().borrarJob(jobId)
                _uiState.update { state ->
                    val nuevaLista = state.historial.filterNot { it.jobId == jobId }
                    val nuevoActual = if (state.jobActual?.jobId == jobId) nuevaLista.firstOrNull() else state.jobActual
                    state.copy(historial = nuevaLista, jobActual = nuevoActual)
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(mensajeEstado = "Error al borrar: ${e.message}") }
            }
        }
    }

    private fun iniciarPolling(jobId: String) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (true) {
                try {
                    val actualizado = api().obtenerJob(jobId)
                    _uiState.update { state ->
                        val nuevaLista = if (state.historial.any { it.jobId == jobId }) {
                            state.historial.map { if (it.jobId == jobId) actualizado else it }
                        } else {
                            listOf(actualizado) + state.historial
                        }
                        state.copy(
                            conectado = true,
                            jobActual = if (state.jobActual?.jobId == jobId) actualizado else state.jobActual,
                            historial = nuevaLista
                        )
                    }
                    if (actualizado.completado || actualizado.conError) break
                } catch (_: Exception) {
                    // Reintenta en el siguiente ciclo
                }
                delay(2000)
            }
        }
    }

    fun descargarArchivo(urlRelativa: String, nombreArchivo: String, mimeType: String) {
        val ctx = getApplication<Application>()
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(urlCompleta(urlRelativa)))
            .setTitle(nombreArchivo)
            .setDescription("HEIDER AI CREATOR")
            .setMimeType(mimeType)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "HeiderAI/$nombreArchivo")
        dm.enqueue(request)
        _uiState.update { it.copy(mensajeEstado = "Descargando $nombreArchivo en Descargas/HeiderAI") }
    }

    fun descargarAmbos(job: JobDualState) {
        job.imagenUrl?.let { descargarArchivo(it, "heider_${job.jobId}.png", "image/png") }
        job.videoUrl?.let { descargarArchivo(it, "heider_${job.jobId}_15s.mp4", "video/mp4") }
    }

    fun compartir(context: Context, job: JobDualState) {
        val texto = buildString {
            append("Creado con HEIDER AI CREATOR\n")
            append("Prompt: ${job.prompt}\n")
            job.imagenUrl?.let { append("Imagen: ${urlCompleta(it)}\n") }
            job.videoUrl?.let { append("Video 15s: ${urlCompleta(it)}") }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, texto)
        }
        context.startActivity(Intent.createChooser(intent, "Compartir creación"))
    }

    fun limpiarMensaje() {
        _uiState.update { it.copy(mensajeEstado = null) }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        super.onCleared()
    }
}

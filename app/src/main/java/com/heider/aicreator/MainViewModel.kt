package com.heider.aicreator

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class UiState(
    val selectedFormat: AspectFormat = AspectFormat.REELS_9_16,
    val prompt: String = "",
    val statusText: String = "Listo · Modo local (foto de galería)",
    val isReady: Boolean = true,
    val isLoading: Boolean = false,
    val progressMessage: String? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val generatedImageFile: File? = null,
    val generatedVideoFile: File? = null,
    val showSettings: Boolean = false,
    val cfAccountId: String = "",
    val cfApiToken: String = "",
    val cfModel: String = PreferencesStore.DEFAULT_CF_MODEL,
    val serverUrl: String = "",
    val apiKey: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesStore(application)
    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        loadSavedSettings()
    }

    private fun loadSavedSettings() {
        val status = if (prefs.hasCloudflareConfig()) {
            "Cloudflare listo · Datos y Wi-Fi"
        } else {
            "Modo local listo · Claves opcionales en Ajustes"
        }
        _uiState.update {
            it.copy(
                cfAccountId = prefs.cfAccountId,
                cfApiToken = prefs.cfApiToken,
                cfModel = prefs.cfModel,
                serverUrl = prefs.serverUrl,
                apiKey = prefs.apiKey,
                statusText = status,
                isReady = true
            )
        }
    }

    fun selectFormat(format: AspectFormat) {
        _uiState.update { it.copy(selectedFormat = format) }
    }

    fun updatePrompt(text: String) {
        _uiState.update { it.copy(prompt = text) }
    }

    fun openSettings() {
        _uiState.update {
            it.copy(
                showSettings = true,
                cfAccountId = prefs.cfAccountId,
                cfApiToken = prefs.cfApiToken,
                cfModel = prefs.cfModel,
                serverUrl = prefs.serverUrl,
                apiKey = prefs.apiKey
            )
        }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun saveAndTestSettings(
        cfAccountId: String,
        cfApiToken: String,
        cfModel: String,
        serverUrl: String,
        apiKey: String
    ) {
        prefs.saveAll(cfAccountId, cfApiToken, cfModel, serverUrl, apiKey)
        _uiState.update {
            it.copy(
                showSettings = false,
                cfAccountId = prefs.cfAccountId,
                cfApiToken = prefs.cfApiToken,
                cfModel = prefs.cfModel,
                serverUrl = prefs.serverUrl,
                apiKey = prefs.apiKey,
                errorMessage = null,
                infoMessage = null
            )
        }
        checkConnection()
    }

    fun checkConnection() {
        viewModelScope.launch {
            when {
                prefs.hasCloudflareConfig() -> {
                    _uiState.update { it.copy(statusText = "Probando Cloudflare...") }
                    val res = ApiClient.verifyCloudflare(prefs.cfAccountId, prefs.cfApiToken)
                    res.fold(
                        onSuccess = { msg ->
                            _uiState.update {
                                it.copy(isReady = true, statusText = msg, infoMessage = msg, errorMessage = null)
                            }
                        },
                        onFailure = { err ->
                            _uiState.update {
                                it.copy(
                                    isReady = false,
                                    statusText = "Revisar claves en Ajustes",
                                    errorMessage = err.message
                                )
                            }
                        }
                    )
                }
                prefs.serverUrl.isNotBlank() -> {
                    _uiState.update { it.copy(statusText = "Probando backend opcional...") }
                    val res = ApiClient.checkOptionalBackend(prefs.serverUrl, prefs.apiKey)
                    res.fold(
                        onSuccess = { msg ->
                            _uiState.update {
                                it.copy(isReady = true, statusText = msg, infoMessage = msg, errorMessage = null)
                            }
                        },
                        onFailure = { err ->
                            _uiState.update {
                                it.copy(
                                    isReady = true,
                                    statusText = "Modo local listo",
                                    errorMessage = err.message
                                )
                            }
                        }
                    )
                }
                else -> {
                    _uiState.update {
                        it.copy(
                            isReady = true,
                            statusText = "Modo local listo · Sin servidor",
                            infoMessage = "Puedes elegir fotos de tu galería ahora, o agregar Cloudflare en Ajustes para crear desde texto."
                        )
                    }
                }
            }
        }
    }

    fun generateFromPrompt() {
        val current = _uiState.value
        if (current.isLoading) return

        if (current.prompt.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Escribe una escena primero.") }
            return
        }

        if (!prefs.hasCloudflareConfig()) {
            _uiState.update {
                it.copy(
                    showSettings = true,
                    infoMessage = "Agrega tu Account ID y API Token de Cloudflare para crear desde texto, o usa el botón + para elegir una foto."
                )
            }
            return
        }

        val app = getApplication<Application>()
        val format = current.selectedFormat

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    progressMessage = "Creando imagen real con IA...",
                    errorMessage = null,
                    infoMessage = null
                )
            }
            try {
                val rawFile = ApiClient.generateImageWithCloudflare(
                    context = app,
                    accountId = prefs.cfAccountId,
                    apiToken = prefs.cfApiToken,
                    model = prefs.cfModel,
                    userPrompt = current.prompt
                ).getOrThrow()

                _uiState.update { it.copy(progressMessage = "Ajustando formato ${format.label}...") }
                val cropped = LocalVideoExporter.cropAndSaveImage(app, Uri.fromFile(rawFile), format)

                _uiState.update { it.copy(progressMessage = "Exportando video MP4 de 15 s...") }
                val video = LocalVideoExporter.export15sMp4(app, cropped, format, 15)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isReady = true,
                        statusText = "Cloudflare listo · Datos y Wi-Fi",
                        progressMessage = null,
                        generatedImageFile = cropped,
                        generatedVideoFile = video,
                        infoMessage = "Imagen y video de 15 s listos (${format.label})."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        progressMessage = null,
                        errorMessage = e.message ?: "No se pudo completar la generación."
                    )
                }
            }
        }
    }

    fun generateFromGalleryImage(uri: Uri) {
        if (_uiState.value.isLoading) return
        val app = getApplication<Application>()
        val format = _uiState.value.selectedFormat

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    progressMessage = "Preparando foto en ${format.label}...",
                    errorMessage = null,
                    infoMessage = null
                )
            }
            try {
                val cropped = LocalVideoExporter.cropAndSaveImage(app, uri, format)
                _uiState.update { it.copy(progressMessage = "Exportando video MP4 de 15 s...") }
                val video = LocalVideoExporter.export15sMp4(app, cropped, format, 15)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        progressMessage = null,
                        generatedImageFile = cropped,
                        generatedVideoFile = video,
                        infoMessage = "Video local de 15 s listo (${format.label})."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        progressMessage = null,
                        errorMessage = e.message ?: "Error al exportar el video local."
                    )
                }
            }
        }
    }

    fun saveImage() {
        val file = _uiState.value.generatedImageFile ?: return
        viewModelScope.launch {
            val res = LocalVideoExporter.saveImageToGallery(getApplication(), file)
            res.fold(
                onSuccess = { msg -> _uiState.update { it.copy(infoMessage = msg, errorMessage = null) } },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            )
        }
    }

    fun saveVideo() {
        val file = _uiState.value.generatedVideoFile ?: return
        viewModelScope.launch {
            val res = LocalVideoExporter.saveVideoToGallery(getApplication(), file)
            res.fold(
                onSuccess = { msg -> _uiState.update { it.copy(infoMessage = msg, errorMessage = null) } },
                onFailure = { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            )
        }
    }
}

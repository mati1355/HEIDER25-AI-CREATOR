package com.heider.aicreator

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.random.Random

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val store = PreferencesStore(appContext)
    private val api = ApiClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeJob: Job? = null

    private val _uiState = MutableStateFlow(
        HeiderUiState(
            settings = store.loadSettings(),
            history = store.loadHistory()
        )
    )
    val uiState: StateFlow<HeiderUiState> = _uiState.asStateFlow()

    init {
        verifyConnections()
    }

    override fun onCleared() {
        activeJob?.cancel()
        scope.cancel()
        super.onCleared()
    }

    fun setMode(mode: CreatorMode) {
        _uiState.update { it.copy(mode = mode, banner = null) }
    }

    fun setPrompt(text: String) {
        _uiState.update { it.copy(prompt = text) }
    }

    fun setEnhancedPromptDraft(text: String?) {
        _uiState.update { it.copy(enhancedPromptDraft = text) }
    }

    fun setAspect(aspect: AspectPreset) {
        _uiState.update { it.copy(aspect = aspect) }
    }

    fun setImageEngine(engine: ImageEngine) {
        _uiState.update { it.copy(imageEngine = engine) }
    }

    fun setVideoEngine(engine: VideoEngine) {
        _uiState.update { it.copy(videoEngine = engine) }
    }

    fun setLocalMotion(motion: LocalMotionMode) {
        _uiState.update { it.copy(localMotion = motion) }
    }

    fun setVideoDuration(duration: VideoDurationMode) {
        _uiState.update { it.copy(videoDuration = duration) }
    }

    fun setAudioPreference(pref: AudioPreference) {
        _uiState.update { it.copy(audioPreference = pref) }
    }

    fun setQuantity(qty: Int) {
        _uiState.update { it.copy(quantity = qty.coerceIn(1, 2)) }
    }

    fun selectGeneratedImage(index: Int) {
        _uiState.update {
            if (index in it.generatedImages.indices) it.copy(selectedImageIndex = index, lastSavedImageUri = null)
            else it
        }
    }

    fun setShowConfigSheet(show: Boolean) {
        _uiState.update { it.copy(showConfigSheet = show) }
    }

    fun setShowSettingsSheet(show: Boolean) {
        _uiState.update { it.copy(showSettingsSheet = show) }
    }

    fun setShowHistorySheet(show: Boolean) {
        _uiState.update { it.copy(showHistorySheet = show) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(banner = null) }
    }

    fun onReferencePicked(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) {
                    LocalVideoExporter.bitmapFromUri(appContext, uri, maxDim = 1280)
                }
                _uiState.update {
                    it.copy(
                        referenceUri = uri,
                        referenceBitmap = bmp,
                        banner = BannerMessage("Foto cargada como referencia.", isError = false)
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(banner = BannerMessage(e.message ?: "No se pudo abrir la foto.", isError = true))
                }
            }
        }
    }

    fun clearReference() {
        _uiState.update { it.copy(referenceUri = null, referenceBitmap = null) }
    }

    fun saveSettingsAndVerify(newSettings: AppSettings) {
        val clean = store.saveSettings(newSettings)
        _uiState.update {
            it.copy(
                settings = clean,
                showSettingsSheet = false,
                banner = null
            )
        }
        verifyConnections()
    }

    fun clearAllKeys() {
        val current = _uiState.value.settings
        val cleared = store.saveSettings(
            current.copy(
                cloudflareAccountId = "",
                cloudflareApiToken = "",
                googleApiKey = "",
                backendApiKey = ""
            )
        )
        _uiState.update {
            it.copy(
                settings = cleared,
                connection = ConnectionStatus(
                    ConnectionKind.LOCAL_ONLY,
                    "Claves borradas · Modo local listo"
                ),
                banner = BannerMessage("Se borraron las claves guardadas en el teléfono.", isError = false)
            )
        }
    }

    fun verifyConnections() {
        val settings = _uiState.value.settings
        if (!settings.hasCloudflare && settings.googleApiKey.isBlank()) {
            _uiState.update {
                it.copy(
                    connection = ConnectionStatus(
                        ConnectionKind.LOCAL_ONLY,
                        "Modo local listo · Configura claves en Ajustes"
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(connection = ConnectionStatus(ConnectionKind.CHECKING, "Verificando conexión..."))
        }

        scope.launch {
            val cfResult = if (settings.hasCloudflare) {
                api.verifyCloudflare(settings.cloudflareAccountId, settings.cloudflareApiToken)
            } else null
            val gResult = if (settings.googleApiKey.isNotBlank()) {
                api.verifyGoogle(settings.googleApiKey)
            } else null

            val cfOk = cfResult?.isSuccess == true
            val gOk = gResult?.isSuccess == true

            val status = when {
                cfOk && gOk -> ConnectionStatus(ConnectionKind.BOTH_OK, "Cloudflare y Google listos")
                cfOk -> ConnectionStatus(ConnectionKind.CLOUDFLARE_OK, "Cloudflare listo · Datos y Wi-Fi")
                gOk -> ConnectionStatus(ConnectionKind.GOOGLE_OK, "Google AI Studio listo")
                cfResult?.isFailure == true -> ConnectionStatus(
                    ConnectionKind.ERROR,
                    cfResult.exceptionOrNull()?.message ?: "Error al validar Cloudflare"
                )
                gResult?.isFailure == true -> ConnectionStatus(
                    ConnectionKind.ERROR,
                    gResult.exceptionOrNull()?.message ?: "Error al validar Google"
                )
                else -> ConnectionStatus(ConnectionKind.LOCAL_ONLY, "Modo local listo")
            }

            _uiState.update { it.copy(connection = status) }
        }
    }

    fun cancelActiveTask() {
        activeJob?.cancel()
        activeJob = null
        _uiState.update {
            it.copy(
                isBusy = false,
                statusText = "",
                progressFraction = null,
                banner = BannerMessage("Operación cancelada.", isError = false)
            )
        }
    }

    fun submitPrimaryAction() {
        val state = _uiState.value
        if (state.isBusy) {
            cancelActiveTask()
            return
        }

        when (state.mode) {
            CreatorMode.IMAGE -> runImageGeneration(state.prompt)
            CreatorMode.VIDEO -> runVideoGeneration(state.prompt)
            CreatorMode.AGENT -> runAgentEnhance(state.prompt)
        }
    }

    fun runImageFromAgentDraft() {
        val draft = _uiState.value.enhancedPromptDraft?.trim().orEmpty()
        if (draft.isBlank()) return
        _uiState.update { it.copy(mode = CreatorMode.IMAGE, prompt = draft) }
        runImageGeneration(draft)
    }

    fun runVideoFromAgentDraft() {
        val draft = _uiState.value.enhancedPromptDraft?.trim().orEmpty()
        if (draft.isBlank()) return
        _uiState.update { it.copy(mode = CreatorMode.VIDEO, prompt = draft) }
        runVideoGeneration(draft)
    }

    private fun runAgentEnhance(ideaRaw: String) {
        val idea = ideaRaw.trim()
        if (idea.isBlank()) {
            _uiState.update { it.copy(banner = BannerMessage("Escribe una idea corta para el Agente.", isError = true)) }
            return
        }
        val state = _uiState.value
        activeJob?.cancel()
        activeJob = scope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    statusText = "Agente (✦) mejorando tu escena...",
                    progressFraction = null,
                    banner = null
                )
            }
            try {
                val (enhanced, usedRemote) = api.enhancePromptWithAgent(
                    settings = state.settings,
                    userIdea = idea,
                    targetMode = CreatorMode.IMAGE,
                    aspect = state.aspect,
                    audioPreference = state.audioPreference
                )
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = "",
                        enhancedPromptDraft = enhanced,
                        enhancedUsedRemoteAi = usedRemote,
                        banner = BannerMessage(
                            if (usedRemote) "Prompt optimizado con Agente IA."
                            else "Prompt optimizado localmente (sin espera de red).",
                            isError = false
                        )
                    )
                }
                if (_uiState.value.settings.agentAutoRun) {
                    runImageGeneration(enhanced)
                }
            } catch (_: CancellationException) {
                // Manejado por cancelActiveTask
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = "",
                        banner = BannerMessage(e.message ?: "Error en Agente.", isError = true)
                    )
                }
            }
        }
    }

    private fun runImageGeneration(promptRaw: String) {
        val prompt = promptRaw.trim()
        val state = _uiState.value
        if (prompt.isBlank()) {
            _uiState.update { it.copy(banner = BannerMessage("Describe la imagen que quieres crear.", isError = true)) }
            return
        }

        val engine = state.imageEngine
        if (engine == ImageEngine.CLOUDFLARE && !state.settings.hasCloudflare) {
            _uiState.update {
                it.copy(
                    showSettingsSheet = true,
                    banner = BannerMessage("Configura Cloudflare Account ID y API Token en Ajustes.", isError = true)
                )
            }
            return
        }
        if (engine == ImageEngine.GOOGLE_GEMINI && !state.settings.hasGoogleImage) {
            _uiState.update {
                it.copy(
                    showSettingsSheet = true,
                    banner = BannerMessage("Configura API Key e ID de Nano Banana en Ajustes → Google.", isError = true)
                )
            }
            return
        }
        if (engine == ImageEngine.BACKEND && !state.settings.hasBackend) {
            _uiState.update {
                it.copy(
                    showSettingsSheet = true,
                    banner = BannerMessage("Configura la URL del backend en Ajustes.", isError = true)
                )
            }
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    statusText = "Creando imagen (${engine.shortLabel})...",
                    progressFraction = null,
                    banner = null,
                    generatedVideoFile = null,
                    lastSavedImageUri = null,
                    lastSavedVideoUri = null
                )
            }
            try {
                val refBytes = state.referenceBitmap?.let {
                    withContext(Dispatchers.IO) { LocalVideoExporter.bitmapToJpegBytes(it, 88) }
                }
                val bitmaps = mutableListOf<Bitmap>()
                val qty = state.quantity.coerceIn(1, 2)
                for (i in 1..qty) {
                    if (qty > 1) {
                        _uiState.update { it.copy(statusText = "Creando imagen $i de $qty (${engine.shortLabel})...") }
                    }
                    val bytes = when (engine) {
                        ImageEngine.CLOUDFLARE -> api.generateCloudflareImage(
                            state.settings,
                            prompt,
                            state.aspect,
                            Random.nextInt(1, 999_999)
                        )
                        ImageEngine.GOOGLE_GEMINI -> api.generateGoogleImage(
                            state.settings,
                            prompt,
                            state.aspect,
                            refBytes
                        )
                        ImageEngine.BACKEND -> api.generateBackendImage(
                            state.settings,
                            prompt,
                            state.aspect
                        )
                    }
                    val bmp = withContext(Dispatchers.IO) {
                        LocalVideoExporter.decodeAndCropToAspect(bytes, state.aspect)
                    }
                    bitmaps.add(bmp)
                }

                val firstBmp = bitmaps.first()
                val histId = UUID.randomUUID().toString()
                val thumbFile = withContext(Dispatchers.IO) {
                    LocalVideoExporter.saveBitmapToInternalFile(appContext, firstBmp, histId)
                }
                val entry = HistoryItem(
                    id = histId,
                    timestampMs = System.currentTimeMillis(),
                    mode = CreatorMode.IMAGE,
                    prompt = prompt,
                    aspect = state.aspect,
                    engineLabel = engine.shortLabel,
                    imagePath = thumbFile.absolutePath
                )
                val updatedHistory = (listOf(entry) + _uiState.value.history).take(25)
                store.saveHistory(updatedHistory)

                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = "",
                        progressFraction = null,
                        generatedImages = bitmaps,
                        selectedImageIndex = 0,
                        generatedVideoFile = null,
                        activeResultPrompt = prompt,
                        activeResultEngine = engine.shortLabel,
                        history = updatedHistory,
                        banner = BannerMessage("Imagen fija lista (${state.aspect.label}).", isError = false)
                    )
                }
            } catch (_: CancellationException) {
                // Cancelado por usuario
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = "",
                        progressFraction = null,
                        banner = BannerMessage(e.message ?: "No se pudo generar la imagen.", isError = true)
                    )
                }
            }
        }
    }

    fun animateCurrentImageToVideo() {
        val state = _uiState.value
        val img = state.activeImage ?: return
        if (state.isBusy) return
        exportLocalVideoFromBitmap(
            bitmap = img,
            prompt = state.activeResultPrompt.ifBlank { state.prompt },
            aspect = state.aspect,
            duration = state.videoDuration,
            motion = state.localMotion
        )
    }

    private fun runVideoGeneration(promptRaw: String) {
        val prompt = promptRaw.trim()
        val state = _uiState.value

        when (state.videoEngine) {
            VideoEngine.LOCAL_MEDIA3 -> {
                val localSource = state.referenceBitmap ?: state.activeImage
                if (localSource != null) {
                    exportLocalVideoFromBitmap(
                        bitmap = localSource,
                        prompt = prompt.ifBlank { "Video desde foto de galería" },
                        aspect = state.aspect,
                        duration = state.videoDuration,
                        motion = state.localMotion
                    )
                    return
                }
                if (prompt.isBlank()) {
                    _uiState.update {
                        it.copy(banner = BannerMessage("Describe tu escena o sube una foto con +.", isError = true))
                    }
                    return
                }
                if (!state.settings.hasCloudflare && !state.settings.hasGoogleImage) {
                    _uiState.update {
                        it.copy(
                            showSettingsSheet = true,
                            banner = BannerMessage("Configura Cloudflare (o sube una foto con +).", isError = true)
                        )
                    }
                    return
                }
                activeJob?.cancel()
                activeJob = scope.launch {
                    _uiState.update {
                        it.copy(
                            isBusy = true,
                            statusText = "Generando fotograma base...",
                            progressFraction = 0.1f,
                            banner = null,
                            lastSavedVideoUri = null
                        )
                    }
                    try {
                        val bytes = if (state.settings.hasCloudflare) {
                            api.generateCloudflareImage(
                                state.settings,
                                prompt,
                                state.aspect,
                                Random.nextInt(1, 999_999)
                            )
                        } else {
                            api.generateGoogleImage(state.settings, prompt, state.aspect, null)
                        }
                        val bmp = withContext(Dispatchers.IO) {
                            LocalVideoExporter.decodeAndCropToAspect(bytes, state.aspect)
                        }
                        _uiState.update {
                            it.copy(
                                generatedImages = listOf(bmp),
                                selectedImageIndex = 0,
                                lastSavedImageUri = null
                            )
                        }
                        exportLocalVideoSuspend(bmp, prompt, state.aspect, state.videoDuration, state.localMotion)
                    } catch (_: CancellationException) {
                    } catch (e: Exception) {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                statusText = "",
                                progressFraction = null,
                                banner = BannerMessage(e.message ?: "Error creando el video local.", isError = true)
                            )
                        }
                    }
                }
            }

            VideoEngine.GOOGLE_VEO -> {
                if (prompt.isBlank()) {
                    _uiState.update { it.copy(banner = BannerMessage("Describe la escena para Veo 3.", isError = true)) }
                    return
                }
                if (!state.settings.hasGoogleVideo) {
                    _uiState.update {
                        it.copy(
                            showSettingsSheet = true,
                            banner = BannerMessage("Configura API Key e ID de Veo 3 en Ajustes → Google.", isError = true)
                        )
                    }
                    return
                }
                activeJob?.cancel()
                activeJob = scope.launch {
                    _uiState.update {
                        it.copy(
                            isBusy = true,
                            statusText = "Preparando escena para Veo 3...",
                            progressFraction = 0.05f,
                            banner = null,
                            lastSavedVideoUri = null
                        )
                    }
                    try {
                        val refBytes = state.referenceBitmap?.let {
                            withContext(Dispatchers.IO) { LocalVideoExporter.bitmapToJpegBytes(it, 88) }
                        }
                        val audioTag = when (state.audioPreference) {
                            AudioPreference.AMBIENT_ONLY -> "Natural ambient environmental sounds only, no background music, no voiceover."
                            AudioPreference.NO_AUDIO -> "Silent scene, no audio."
                            AudioPreference.WITH_VOICE -> "Natural calm voice matching the request with subtle ambient sound."
                        }
                        val veoPrompt = "$prompt. $audioTag"
                        val clip1 = api.generateGoogleVeoVideo(
                            context = appContext,
                            settings = state.settings,
                            prompt = veoPrompt,
                            aspect = state.aspect,
                            durationSeconds = 8,
                            referenceBytes = refBytes,
                            onProgress = { msg, pct ->
                                val scaled = pct?.let {
                                    if (state.videoDuration == VideoDurationMode.FULL_15S) it * 0.45f else it
                                }
                                _uiState.update { it.copy(statusText = msg, progressFraction = scaled) }
                            }
                        )

                        val finalVideo: File
                        var noteSuffix = ""
                        if (state.videoDuration == VideoDurationMode.FULL_15S) {
                            val lastFrame = withContext(Dispatchers.IO) { api.extractLastFrameJpeg(clip1) }
                            val clip2 = try {
                                api.generateGoogleVeoVideo(
                                    context = appContext,
                                    settings = state.settings,
                                    prompt = "Seamless natural continuation of the exact same scene, camera angle, lighting, and ambience. $veoPrompt",
                                    aspect = state.aspect,
                                    durationSeconds = 8,
                                    referenceBytes = lastFrame,
                                    onProgress = { msg, pct ->
                                        val scaled = pct?.let { 0.45f + it * 0.45f }
                                        _uiState.update { it.copy(statusText = "Toma 2/2: $msg", progressFraction = scaled) }
                                    }
                                )
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                noteSuffix = " (se guardó solo toma 1 porque la toma 2 falló)"
                                null
                            }

                            finalVideo = if (clip2 != null) {
                                _uiState.update { it.copy(statusText = "Uniendo tomas en MP4 (~15 s)...", progressFraction = 0.92f) }
                                val merged = File(appContext.cacheDir, "heider_veo15_${System.currentTimeMillis()}.mp4")
                                LocalVideoExporter.concatVideos(
                                    context = appContext,
                                    clipFiles = listOf(clip1, clip2),
                                    outputFile = merged,
                                    stripAudio = state.audioPreference == AudioPreference.NO_AUDIO,
                                    onProgress = { p ->
                                        _uiState.update { it.copy(progressFraction = 0.92f + p * 0.08f) }
                                    }
                                )
                                merged
                            } else {
                                clip1
                            }
                        } else {
                            finalVideo = clip1
                        }

                        val histId = UUID.randomUUID().toString()
                        val savedCopy = withContext(Dispatchers.IO) {
                            LocalVideoExporter.copyFileToInternalFile(appContext, finalVideo, histId)
                        }
                        val thumbPath = withContext(Dispatchers.IO) {
                            api.extractLastFrameJpeg(finalVideo)?.let { frameBytes ->
                                val fb = BitmapFactory.decodeByteArray(frameBytes, 0, frameBytes.size)
                                if (fb != null) LocalVideoExporter.saveBitmapToInternalFile(appContext, fb, histId).absolutePath
                                else null
                            }
                        }
                        val entry = HistoryItem(
                            id = histId,
                            timestampMs = System.currentTimeMillis(),
                            mode = CreatorMode.VIDEO,
                            prompt = prompt,
                            aspect = state.aspect,
                            engineLabel = "Veo 3",
                            imagePath = thumbPath,
                            videoPath = savedCopy.absolutePath
                        )
                        val updatedHistory = (listOf(entry) + _uiState.value.history).take(25)
                        store.saveHistory(updatedHistory)

                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                statusText = "",
                                progressFraction = null,
                                generatedVideoFile = savedCopy,
                                activeResultPrompt = prompt,
                                activeResultEngine = "Veo 3",
                                history = updatedHistory,
                                banner = BannerMessage("Video Veo 3 listo$noteSuffix.", isError = false)
                            )
                        }
                    } catch (_: CancellationException) {
                    } catch (e: Exception) {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                statusText = "",
                                progressFraction = null,
                                banner = BannerMessage(e.message ?: "Error generando video en Veo 3.", isError = true)
                            )
                        }
                    }
                }
            }

            VideoEngine.BACKEND -> {
                if (prompt.isBlank()) {
                    _uiState.update { it.copy(banner = BannerMessage("Describe la escena para el backend.", isError = true)) }
                    return
                }
                activeJob?.cancel()
                activeJob = scope.launch {
                    _uiState.update {
                        it.copy(isBusy = true, statusText = "Creando video en backend opcional...", progressFraction = null, banner = null)
                    }
                    try {
                        val file = api.generateBackendVideo(
                            appContext,
                            state.settings,
                            prompt,
                            state.aspect,
                            state.videoDuration.seconds
                        )
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                statusText = "",
                                generatedVideoFile = file,
                                activeResultPrompt = prompt,
                                activeResultEngine = "Backend",
                                banner = BannerMessage("Video recibido del backend.", isError = false)
                            )
                        }
                    } catch (_: CancellationException) {
                    } catch (e: Exception) {
                        _uiState.update {
                            it.copy(isBusy = false, statusText = "", banner = BannerMessage(e.message ?: "Error del backend.", isError = true))
                        }
                    }
                }
            }
        }
    }

    private fun exportLocalVideoFromBitmap(
        bitmap: Bitmap,
        prompt: String,
        aspect: AspectPreset,
        duration: VideoDurationMode,
        motion: LocalMotionMode
    ) {
        activeJob?.cancel()
        activeJob = scope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    statusText = "Exportando MP4 (${duration.shortLabel} · ${motion.shortLabel})...",
                    progressFraction = 0.05f,
                    banner = null,
                    lastSavedVideoUri = null
                )
            }
            try {
                exportLocalVideoSuspend(bitmap, prompt, aspect, duration, motion)
            } catch (_: CancellationException) {
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusText = "",
                        progressFraction = null,
                        banner = BannerMessage(e.message ?: "Error exportando video local.", isError = true)
                    )
                }
            }
        }
    }

    private suspend fun exportLocalVideoSuspend(
        bitmap: Bitmap,
        prompt: String,
        aspect: AspectPreset,
        duration: VideoDurationMode,
        motion: LocalMotionMode
    ) {
        val outFile = File(appContext.cacheDir, "heider_local_${System.currentTimeMillis()}.mp4")
        LocalVideoExporter.exportImageToVideo(
            context = appContext,
            bitmap = bitmap,
            aspect = aspect,
            durationSeconds = duration.seconds,
            motionMode = motion,
            outputFile = outFile,
            onProgress = { pct ->
                _uiState.update {
                    it.copy(
                        statusText = "Exportando MP4 (${duration.shortLabel} · ${motion.shortLabel}) ${(pct * 100).toInt()}%",
                        progressFraction = pct
                    )
                }
            }
        )
        val histId = UUID.randomUUID().toString()
        val savedVideo = withContext(Dispatchers.IO) {
            LocalVideoExporter.copyFileToInternalFile(appContext, outFile, histId)
        }
        val thumbFile = withContext(Dispatchers.IO) {
            LocalVideoExporter.saveBitmapToInternalFile(appContext, bitmap, histId)
        }
        val entry = HistoryItem(
            id = histId,
            timestampMs = System.currentTimeMillis(),
            mode = CreatorMode.VIDEO,
            prompt = prompt,
            aspect = aspect,
            engineLabel = "Media3 · ${motion.shortLabel}",
            imagePath = thumbFile.absolutePath,
            videoPath = savedVideo.absolutePath
        )
        val updatedHistory = (listOf(entry) + _uiState.value.history).take(25)
        store.saveHistory(updatedHistory)

        _uiState.update {
            it.copy(
                isBusy = false,
                statusText = "",
                progressFraction = null,
                generatedVideoFile = savedVideo,
                activeResultPrompt = prompt,
                activeResultEngine = "Media3 · ${motion.shortLabel}",
                history = updatedHistory,
                banner = BannerMessage("Video ${duration.shortLabel} listo (${motion.label}).", isError = false)
            )
        }
    }

    fun saveCurrentImage() {
        val bmp = _uiState.value.activeImage ?: return
        scope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    LocalVideoExporter.saveImageToGallery(appContext, bmp)
                }
                _uiState.update {
                    it.copy(
                        lastSavedImageUri = uri,
                        banner = BannerMessage("Foto guardada en Pictures/HeiderAI.", isError = false)
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(banner = BannerMessage(e.message ?: "Error guardando foto.", isError = true))
                }
            }
        }
    }

    fun saveCurrentVideo() {
        val videoFile = _uiState.value.generatedVideoFile ?: return
        scope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    LocalVideoExporter.saveVideoToGallery(appContext, videoFile)
                }
                _uiState.update {
                    it.copy(
                        lastSavedVideoUri = uri,
                        banner = BannerMessage("Video guardado en Movies/HeiderAI.", isError = false)
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(banner = BannerMessage(e.message ?: "Error guardando video.", isError = true))
                }
            }
        }
    }

    fun shareCurrent() {
        val state = _uiState.value
        scope.launch {
            try {
                val isVideo = state.generatedVideoFile != null
                val uri: Uri
                val mime: String
                if (isVideo) {
                    uri = state.lastSavedVideoUri ?: withContext(Dispatchers.IO) {
                        LocalVideoExporter.saveVideoToGallery(appContext, state.generatedVideoFile!!)
                    }
                    mime = "video/mp4"
                    _uiState.update { it.copy(lastSavedVideoUri = uri) }
                } else {
                    val bmp = state.activeImage ?: return@launch
                    uri = state.lastSavedImageUri ?: withContext(Dispatchers.IO) {
                        LocalVideoExporter.saveImageToGallery(appContext, bmp)
                    }
                    mime = "image/jpeg"
                    _uiState.update { it.copy(lastSavedImageUri = uri) }
                }

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(shareIntent, "Compartir creación").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(chooser)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(banner = BannerMessage(e.message ?: "No se pudo compartir.", isError = true))
                }
            }
        }
    }

    fun reuseCurrentPrompt() {
        val p = _uiState.value.activeResultPrompt
        if (p.isNotBlank()) {
            _uiState.update { it.copy(prompt = p, banner = BannerMessage("Prompt cargado en la barra.", isError = false)) }
        }
    }

    fun loadHistoryItem(item: HistoryItem) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                item.imagePath?.let { path ->
                    val f = File(path)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
                }
            }
            val videoFile = item.videoPath?.let { File(it) }?.takeIf { it.exists() }
            _uiState.update {
                it.copy(
                    mode = item.mode,
                    prompt = item.prompt,
                    aspect = item.aspect,
                    generatedImages = if (bmp != null) listOf(bmp) else emptyList(),
                    selectedImageIndex = 0,
                    generatedVideoFile = videoFile,
                    activeResultPrompt = item.prompt,
                    activeResultEngine = item.engineLabel,
                    lastSavedImageUri = null,
                    lastSavedVideoUri = null,
                    showHistorySheet = false
                )
            }
        }
    }

    fun deleteHistoryItem(item: HistoryItem) {
        item.imagePath?.let { runCatching { File(it).delete() } }
        item.videoPath?.let { runCatching { File(it).delete() } }
        val remaining = _uiState.value.history.filterNot { it.id == item.id }
        store.saveHistory(remaining)
        _uiState.update { it.copy(history = remaining) }
    }
}

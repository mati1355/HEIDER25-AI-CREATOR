package com.heider.aicreator

import android.graphics.Bitmap
import android.net.Uri
import java.io.File

const val DEFAULT_CLOUDFLARE_IMAGE_MODEL = "@cf/black-forest-labs/flux-1-schnell"
const val DEFAULT_CLOUDFLARE_AGENT_MODEL = "@cf/deepseek-ai/deepseek-v4.1-flash-1017"

const val DEFAULT_HEIDER_STYLE_RULES =
    "Natural hyperrealistic candid smartphone capture aesthetic, balanced neutral daylight, " +
        "authentic unedited colors, realistic textures and depth. " +
        "No yellow or golden filters, no heavy HDR, no CGI or cartoon look, " +
        "no text, no subtitles, no logos, no watermarks, no deformed hands or unreadable license plates/dashboards. " +
        "Eye-level natural composition with coherent geometry. " +
        "For video scenes: natural ambient environmental sounds only (wind, water, birds, footsteps, distant traffic), " +
        "no background music and no robotic voiceover unless explicitly requested."

enum class CreatorMode(val label: String) {
    IMAGE("Imagen"),
    VIDEO("Video"),
    AGENT("Agente")
}

enum class AspectPreset(
    val label: String,
    val shortLabel: String,
    val apiRatio: String,
    val outWidth: Int,
    val outHeight: Int,
    val veoRatio: String
) {
    REELS_9_16("9:16 Reels", "9:16", "9:16", 720, 1280, "9:16"),
    PORTRAIT_3_4("3:4 Retrato", "3:4", "3:4", 768, 1024, "9:16"),
    SOCIAL_4_5("4:5 Social", "4:5", "4:5", 864, 1080, "9:16"),
    SQUARE_1_1("1:1 Cuadrado", "1:1", "1:1", 1024, 1024, "9:16"),
    LANDSCAPE_16_9("16:9 Horizontal", "16:9", "16:9", 1280, 720, "16:9"),
    PHOTO_2_3("2:3 Foto", "2:3", "2:3", 720, 1080, "9:16")
}

enum class ImageEngine(val label: String, val shortLabel: String) {
    CLOUDFLARE("Cloudflare Workers AI", "CF Flux"),
    GOOGLE_GEMINI("Google AI Studio (Nano Banana)", "Nano Banana"),
    BACKEND("Backend privado opcional", "Backend")
}

enum class VideoEngine(val label: String, val shortLabel: String) {
    LOCAL_MEDIA3("Local Media3 (sin costo)", "Media3"),
    GOOGLE_VEO("Google Veo 3 (IA real · API)", "Veo 3"),
    BACKEND("Backend privado opcional", "Backend")
}

enum class LocalMotionMode(val label: String, val shortLabel: String) {
    FIXED("Fijo (sin zoom)", "Fijo"),
    SMOOTH_ZOOM("Zoom suave", "Zoom")
}

enum class VideoDurationMode(val label: String, val shortLabel: String, val seconds: Int) {
    CLIP_8S("Clip directo (~8 s)", "8s", 8),
    FULL_15S("Completo (15 s)", "15s", 15)
}

enum class AudioPreference(val label: String, val shortLabel: String) {
    AMBIENT_ONLY("Solo ambiente", "Ambiente"),
    NO_AUDIO("Sin audio", "Mudo"),
    WITH_VOICE("Con voz / guion", "Voz")
}

enum class ConnectionKind {
    LOCAL_ONLY,
    CHECKING,
    CLOUDFLARE_OK,
    GOOGLE_OK,
    BOTH_OK,
    ERROR
}

data class ConnectionStatus(
    val kind: ConnectionKind = ConnectionKind.LOCAL_ONLY,
    val message: String = "Modo local listo · Configura claves en Ajustes"
)

data class AppSettings(
    val cloudflareAccountId: String = "",
    val cloudflareApiToken: String = "",
    val cloudflareImageModel: String = DEFAULT_CLOUDFLARE_IMAGE_MODEL,
    val cloudflareAgentModel: String = DEFAULT_CLOUDFLARE_AGENT_MODEL,
    val googleApiKey: String = "",
    val googleImageModel: String = "",
    val googleVideoModel: String = "",
    val backendBaseUrl: String = "",
    val backendApiKey: String = "",
    val styleRules: String = DEFAULT_HEIDER_STYLE_RULES,
    val agentAutoRun: Boolean = false
) {
    val hasCloudflare: Boolean
        get() = cloudflareAccountId.isNotBlank() && cloudflareApiToken.isNotBlank()

    val hasGoogleImage: Boolean
        get() = googleApiKey.isNotBlank() && googleImageModel.isNotBlank()

    val hasGoogleVideo: Boolean
        get() = googleApiKey.isNotBlank() && googleVideoModel.isNotBlank()

    val hasBackend: Boolean
        get() = backendBaseUrl.isNotBlank()
}

data class HistoryItem(
    val id: String,
    val timestampMs: Long,
    val mode: CreatorMode,
    val prompt: String,
    val aspect: AspectPreset,
    val engineLabel: String,
    val imagePath: String? = null,
    val videoPath: String? = null
)

data class BannerMessage(
    val text: String,
    val isError: Boolean
)

data class HeiderUiState(
    val settings: AppSettings = AppSettings(),
    val connection: ConnectionStatus = ConnectionStatus(),
    val mode: CreatorMode = CreatorMode.IMAGE,
    val prompt: String = "",
    val enhancedPromptDraft: String? = null,
    val enhancedUsedRemoteAi: Boolean = false,
    val aspect: AspectPreset = AspectPreset.REELS_9_16,
    val imageEngine: ImageEngine = ImageEngine.CLOUDFLARE,
    val videoEngine: VideoEngine = VideoEngine.LOCAL_MEDIA3,
    val localMotion: LocalMotionMode = LocalMotionMode.FIXED,
    val videoDuration: VideoDurationMode = VideoDurationMode.FULL_15S,
    val audioPreference: AudioPreference = AudioPreference.AMBIENT_ONLY,
    val quantity: Int = 1,
    val referenceUri: Uri? = null,
    val referenceBitmap: Bitmap? = null,
    val generatedImages: List<Bitmap> = emptyList(),
    val selectedImageIndex: Int = 0,
    val generatedVideoFile: File? = null,
    val lastSavedImageUri: Uri? = null,
    val lastSavedVideoUri: Uri? = null,
    val activeResultPrompt: String = "",
    val activeResultEngine: String = "",
    val isBusy: Boolean = false,
    val statusText: String = "",
    val progressFraction: Float? = null,
    val banner: BannerMessage? = null,
    val history: List<HistoryItem> = emptyList(),
    val showConfigSheet: Boolean = false,
    val showSettingsSheet: Boolean = false,
    val showHistorySheet: Boolean = false
) {
    val activeImage: Bitmap?
        get() = generatedImages.getOrNull(selectedImageIndex)

    val hasResult: Boolean
        get() = activeImage != null || generatedVideoFile != null
}

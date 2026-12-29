package com.heider.aicreator

enum class AspectFormat(
    val ratio: String,
    val label: String,
    val width: Int,
    val height: Int
) {
    REELS_9_16("9:16", "9:16 Reels", 720, 1280),
    PORTRAIT_3_4("3:4", "3:4 Retrato", 768, 1024),
    SOCIAL_4_5("4:5", "4:5 Social", 768, 960),
    SQUARE_1_1("1:1", "1:1 Cuadrado", 1024, 1024),
    WIDE_16_9("16:9", "16:9 Horizontal", 1280, 720),
    PHOTO_2_3("2:3", "2:3 Foto", 768, 1152)
}

data class HealthResponse(
    val ok: Boolean = false,
    val mode: String = "local"
)

data class JobResponse(
    val jobId: String = "",
    val status: String = "",
    val imageUrl: String? = null,
    val videoUrl: String? = null
)

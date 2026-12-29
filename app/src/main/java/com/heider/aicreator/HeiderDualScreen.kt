package com.heider.aicreator

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private object HeiderColors {
    val Bg = Color(0xFF0B1220)
    val Surface = Color(0xFF131C2E)
    val SurfaceElevated = Color(0xFF1C2740)
    val Border = Color(0xFF26334D)
    val Accent = Color(0xFF2E7BFF)
    val AccentSoft = Color(0x332E7BFF)
    val Green = Color(0xFF22C55E)
    val GreenBg = Color(0xFF0F2C1E)
    val Amber = Color(0xFFF59E0B)
    val Red = Color(0xFFEF4444)
    val RedBg = Color(0xFF361418)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeiderDualScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    val haptic = LocalHapticFeedback.current

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        viewModel.onReferencePicked(uri)
    }

    val openGallery: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HeiderColors.Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            HeaderBar(
                connection = state.connection,
                historyCount = state.history.size,
                onHistoryClick = { viewModel.setShowHistorySheet(true) },
                onRefreshClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.verifyConnections()
                },
                onSettingsClick = { viewModel.setShowSettingsSheet(true) }
            )

            AnimatedVisibility(visible = state.banner != null) {
                state.banner?.let { banner ->
                    BannerBar(
                        banner = banner,
                        onDismiss = { viewModel.dismissBanner() }
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val isLandscape = maxWidth > maxHeight
                if (isLandscape) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight()
                        ) {
                            PreviewArea(
                                state = state,
                                modifier = Modifier.weight(1f),
                                onUploadClick = openGallery,
                                onSelectImage = { viewModel.selectGeneratedImage(it) },
                                onCancel = { viewModel.cancelActiveTask() }
                            )
                            if (state.hasResult && !state.isBusy) {
                                Spacer(Modifier.height(6.dp))
                                ResultActionBar(
                                    state = state,
                                    onSaveImage = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.saveCurrentImage()
                                    },
                                    onSaveVideo = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.saveCurrentVideo()
                                    },
                                    onAnimate = { viewModel.animateCurrentImageToVideo() },
                                    onReuse = { viewModel.reuseCurrentPrompt() },
                                    onShare = { viewModel.shareCurrent() }
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.42f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            AgentDraftCard(
                                draft = state.enhancedPromptDraft,
                                usedRemote = state.enhancedUsedRemoteAi,
                                onDraftChange = { viewModel.setEnhancedPromptDraft(it) },
                                onRunImage = { viewModel.runImageFromAgentDraft() },
                                onRunVideo = { viewModel.runVideoFromAgentDraft() },
                                onClose = { viewModel.setEnhancedPromptDraft(null) }
                            )
                            FloatingModeBar(
                                activeMode = state.mode,
                                onModeSelect = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setMode(it)
                                }
                            )
                            Spacer(Modifier.height(8.dp))
                            ComposerCard(
                                state = state,
                                onPromptChange = { viewModel.setPrompt(it) },
                                onAttachClick = openGallery,
                                onClearReference = { viewModel.clearReference() },
                                onConfigClick = { viewModel.setShowConfigSheet(true) },
                                onSubmit = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.submitPrimaryAction()
                                }
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        PreviewArea(
                            state = state,
                            modifier = Modifier.weight(1f),
                            onUploadClick = openGallery,
                            onSelectImage = { viewModel.selectGeneratedImage(it) },
                            onCancel = { viewModel.cancelActiveTask() }
                        )

                        if (state.hasResult && !state.isBusy) {
                            Spacer(Modifier.height(8.dp))
                            ResultActionBar(
                                state = state,
                                onSaveImage = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.saveCurrentImage()
                                },
                                onSaveVideo = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.saveCurrentVideo()
                                },
                                onAnimate = { viewModel.animateCurrentImageToVideo() },
                                onReuse = { viewModel.reuseCurrentPrompt() },
                                onShare = { viewModel.shareCurrent() }
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        AgentDraftCard(
                            draft = state.enhancedPromptDraft,
                            usedRemote = state.enhancedUsedRemoteAi,
                            onDraftChange = { viewModel.setEnhancedPromptDraft(it) },
                            onRunImage = { viewModel.runImageFromAgentDraft() },
                            onRunVideo = { viewModel.runVideoFromAgentDraft() },
                            onClose = { viewModel.setEnhancedPromptDraft(null) }
                        )

                        FloatingModeBar(
                            activeMode = state.mode,
                            onModeSelect = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setMode(it)
                            }
                        )

                        Spacer(Modifier.height(8.dp))

                        ComposerCard(
                            state = state,
                            onPromptChange = { viewModel.setPrompt(it) },
                            onAttachClick = openGallery,
                            onClearReference = { viewModel.clearReference() },
                            onConfigClick = { viewModel.setShowConfigSheet(true) },
                            onSubmit = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.submitPrimaryAction()
                            }
                        )

                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }

    if (state.showConfigSheet) {
        QuickConfigSheet(
            state = state,
            onDismiss = { viewModel.setShowConfigSheet(false) },
            onImageEngine = { viewModel.setImageEngine(it) },
            onVideoEngine = { viewModel.setVideoEngine(it) },
            onAspect = { viewModel.setAspect(it) },
            onQuantity = { viewModel.setQuantity(it) },
            onMotion = { viewModel.setLocalMotion(it) },
            onDuration = { viewModel.setVideoDuration(it) },
            onAudio = { viewModel.setAudioPreference(it) },
            onOpenSettings = {
                viewModel.setShowConfigSheet(false)
                viewModel.setShowSettingsSheet(true)
            }
        )
    }

    if (state.showSettingsSheet) {
        SettingsSheet(
            current = state.settings,
            onDismiss = { viewModel.setShowSettingsSheet(false) },
            onSaveAndVerify = { viewModel.saveSettingsAndVerify(it) },
            onClearKeys = { viewModel.clearAllKeys() }
        )
    }

    if (state.showHistorySheet) {
        HistorySheet(
            items = state.history,
            onDismiss = { viewModel.setShowHistorySheet(false) },
            onSelect = { viewModel.loadHistoryItem(it) },
            onDelete = { viewModel.deleteHistoryItem(it) }
        )
    }
}

@Composable
private fun HeaderBar(
    connection: ConnectionStatus,
    historyCount: Int,
    onHistoryClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val dotColor = when (connection.kind) {
        ConnectionKind.CLOUDFLARE_OK, ConnectionKind.GOOGLE_OK, ConnectionKind.BOTH_OK -> HeiderColors.Green
        ConnectionKind.CHECKING, ConnectionKind.LOCAL_ONLY -> HeiderColors.Amber
        ConnectionKind.ERROR -> HeiderColors.Red
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "HEIDER AI CREATOR",
                color = HeiderColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = connection.message,
                    color = HeiderColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(onClick = onHistoryClick) {
            Box(contentAlignment = Alignment.TopEnd) {
                HistoryIcon(color = HeiderColors.TextPrimary, size = 21.dp)
                if (historyCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(HeiderColors.Accent)
                    )
                }
            }
        }
        IconButton(onClick = onRefreshClick) {
            RefreshIcon(color = HeiderColors.TextPrimary, size = 21.dp)
        }
        IconButton(onClick = onSettingsClick) {
            SettingsIcon(color = HeiderColors.TextPrimary, size = 21.dp)
        }
    }
}

@Composable
private fun BannerBar(
    banner: BannerMessage,
    onDismiss: () -> Unit
) {
    val bg = if (banner.isError) HeiderColors.RedBg else HeiderColors.GreenBg
    val border = if (banner.isError) HeiderColors.Red.copy(alpha = 0.5f) else HeiderColors.Green.copy(alpha = 0.45f)
    val fg = if (banner.isError) Color(0xFFFCA5A5) else Color(0xFFBBF7D0)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = banner.text,
            color = fg,
            fontSize = 12.5.sp,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            CloseIcon(color = fg, size = 14.dp)
        }
    }
}

@Composable
private fun PreviewArea(
    state: HeiderUiState,
    modifier: Modifier = Modifier,
    onUploadClick: () -> Unit,
    onSelectImage: (Int) -> Unit,
    onCancel: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(HeiderColors.Surface.copy(alpha = 0.65f))
            .border(1.dp, HeiderColors.Border.copy(alpha = 0.7f), RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center
    ) {
        when {
            state.isBusy -> {
                ShimmerLoadingState(
                    statusText = state.statusText.ifBlank { "Procesando..." },
                    progressFraction = state.progressFraction,
                    onCancel = onCancel
                )
            }

            state.generatedVideoFile != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        VideoPreviewPlayer(
                            videoFile = state.generatedVideoFile,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(16.dp))
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = state.activeResultEngine,
                        color = HeiderColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            state.activeImage != null -> {
                val activeBmp = state.activeImage!!
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = activeBmp.asImageBitmap(),
                            contentDescription = "Imagen generada",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(16.dp))
                        )
                    }
                    if (state.generatedImages.size > 1) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.generatedImages.forEachIndexed { idx, bmp ->
                                val selected = idx == state.selectedImageIndex
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Variante ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) HeiderColors.Accent else HeiderColors.Border,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable { onSelectImage(idx) }
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(HeiderColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.mode == CreatorMode.VIDEO) {
                            VideoIcon(color = HeiderColors.TextSecondary, size = 26.dp)
                        } else if (state.mode == CreatorMode.AGENT) {
                            SparkleIcon(color = HeiderColors.Accent, size = 26.dp)
                        } else {
                            ImageIcon(color = HeiderColors.TextSecondary, size = 26.dp)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Aún no hay elementos.\nCrea uno o súbelo desde tu galería.",
                        color = HeiderColors.TextSecondary,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = onUploadClick,
                        shape = RoundedCornerShape(999.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, HeiderColors.Border),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = HeiderColors.SurfaceElevated,
                            contentColor = HeiderColors.TextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        UploadIcon(color = HeiderColors.TextPrimary, size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Subir", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShimmerLoadingState(
    statusText: String,
    progressFraction: Float?,
    onCancel: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerShift"
    )
    val brush = Brush.linearGradient(
        colors = listOf(
            HeiderColors.Surface,
            HeiderColors.SurfaceElevated,
            HeiderColors.Surface
        ),
        start = Offset(shift - 400f, 0f),
        end = Offset(shift, 400f)
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(brush),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            CircularProgressIndicator(
                color = HeiderColors.Accent,
                strokeWidth = 3.dp,
                modifier = Modifier.size(38.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = statusText,
                color = HeiderColors.TextPrimary,
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Medium
            )
            if (progressFraction != null) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    color = HeiderColors.Accent,
                    trackColor = HeiderColors.Border,
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onCancel) {
                Text("Cancelar", color = HeiderColors.TextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun VideoPreviewPlayer(
    videoFile: File,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember(videoFile) { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }

    val exoPlayer = remember(videoFile) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            prepare()
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    Box(modifier = modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view -> view.player = exoPlayer },
            modifier = Modifier.fillMaxSize()
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isPlaying) "Pausar" else "Reproducir",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable {
                    isPlaying = !isPlaying
                    if (isPlaying) exoPlayer.play() else exoPlayer.pause()
                }
            )
            Text(
                text = if (isMuted) "Activar audio" else "Silenciar",
                color = HeiderColors.TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.clickable {
                    isMuted = !isMuted
                    exoPlayer.volume = if (isMuted) 0f else 1f
                }
            )
        }
    }
}

@Composable
private fun ResultActionBar(
    state: HeiderUiState,
    onSaveImage: () -> Unit,
    onSaveVideo: () -> Unit,
    onAnimate: () -> Unit,
    onReuse: () -> Unit,
    onShare: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.activeImage != null) {
            ActionPill(
                label = "Guardar foto",
                primary = state.generatedVideoFile == null,
                onClick = onSaveImage
            )
        }
        if (state.generatedVideoFile != null) {
            ActionPill(
                label = "Guardar video",
                primary = true,
                onClick = onSaveVideo
            )
        } else if (state.activeImage != null) {
            ActionPill(
                label = "Animar ${state.videoDuration.shortLabel}",
                primary = false,
                onClick = onAnimate
            )
        }
        ActionPill(label = "Reutilizar", primary = false, onClick = onReuse)
        ActionPill(label = "Compartir", primary = false, onClick = onShare)
    }
}

@Composable
private fun ActionPill(
    label: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (primary) HeiderColors.Accent else HeiderColors.SurfaceElevated)
            .border(
                1.dp,
                if (primary) HeiderColors.Accent else HeiderColors.Border,
                RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (primary) Color.White else HeiderColors.TextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun FloatingModeBar(
    activeMode: CreatorMode,
    onModeSelect: (CreatorMode) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(HeiderColors.Surface)
            .border(1.dp, HeiderColors.Border, RoundedCornerShape(999.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CreatorMode.values().forEach { mode ->
            val selected = mode == activeMode
            val bg = if (selected) HeiderColors.SurfaceElevated else Color.Transparent
            val fg = if (selected) HeiderColors.TextPrimary else HeiderColors.TextSecondary
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(bg)
                    .clickable { onModeSelect(mode) }
                    .padding(horizontal = if (selected) 14.dp else 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (mode) {
                    CreatorMode.IMAGE -> ImageIcon(color = fg, size = 16.dp)
                    CreatorMode.VIDEO -> VideoIcon(color = fg, size = 16.dp)
                    CreatorMode.AGENT -> SparkleIcon(color = if (selected) HeiderColors.Accent else fg, size = 16.dp)
                }
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = mode.label,
                        color = fg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentDraftCard(
    draft: String?,
    usedRemote: Boolean,
    onDraftChange: (String) -> Unit,
    onRunImage: () -> Unit,
    onRunVideo: () -> Unit,
    onClose: () -> Unit
) {
    if (draft == null) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(HeiderColors.Surface)
            .border(1.dp, HeiderColors.Accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SparkleIcon(color = HeiderColors.Accent, size = 15.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (usedRemote) "Prompt mejorado (IA)" else "Prompt mejorado (local)",
                color = HeiderColors.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                CloseIcon(color = HeiderColors.TextSecondary, size = 14.dp)
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = onDraftChange,
            textStyle = TextStyle(color = HeiderColors.TextPrimary, fontSize = 12.5.sp),
            maxLines = 4,
            colors = heiderFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionPill(label = "Crear Imagen", primary = true, onClick = onRunImage)
            ActionPill(label = "Crear Video", primary = false, onClick = onRunVideo)
        }
    }
}

@Composable
private fun ComposerCard(
    state: HeiderUiState,
    onPromptChange: (String) -> Unit,
    onAttachClick: () -> Unit,
    onClearReference: () -> Unit,
    onConfigClick: () -> Unit,
    onSubmit: () -> Unit
) {
    val chipText = when (state.mode) {
        CreatorMode.IMAGE -> "${state.imageEngine.shortLabel} · ${state.aspect.shortLabel} · ×${state.quantity}"
        CreatorMode.VIDEO -> when (state.videoEngine) {
            VideoEngine.LOCAL_MEDIA3 -> "Media3 · ${state.videoDuration.shortLabel} · ${state.localMotion.shortLabel}"
            VideoEngine.GOOGLE_VEO -> "Veo 3 · ${state.videoDuration.shortLabel} · ${state.audioPreference.shortLabel}"
            VideoEngine.BACKEND -> "Backend · ${state.videoDuration.shortLabel} · ${state.aspect.shortLabel}"
        }
        CreatorMode.AGENT -> "Estilo natural · ${state.aspect.shortLabel}"
    }

    val placeholderText = when (state.mode) {
        CreatorMode.IMAGE -> "¿Qué quieres crear?"
        CreatorMode.VIDEO -> "Describe la escena del video..."
        CreatorMode.AGENT -> "Escribe tu idea corta en español..."
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(HeiderColors.Surface)
            .border(1.dp, HeiderColors.Border, RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (state.referenceBitmap != null) {
            Row(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(HeiderColors.SurfaceElevated)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    bitmap = state.referenceBitmap.asImageBitmap(),
                    contentDescription = "Foto de referencia",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Foto de referencia lista",
                    color = HeiderColors.TextPrimary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClearReference),
                    contentAlignment = Alignment.Center
                ) {
                    CloseIcon(color = HeiderColors.TextSecondary, size = 12.dp)
                }
            }
        }

        OutlinedTextField(
            value = state.prompt,
            onValueChange = onPromptChange,
            placeholder = {
                Text(
                    text = placeholderText,
                    color = HeiderColors.TextMuted,
                    fontSize = 15.sp
                )
            },
            textStyle = TextStyle(color = HeiderColors.TextPrimary, fontSize = 15.sp),
            maxLines = 4,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                cursorColor = HeiderColors.Accent,
                focusedTextColor = HeiderColors.TextPrimary,
                unfocusedTextColor = HeiderColors.TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        )

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(HeiderColors.SurfaceElevated)
                    .border(1.dp, HeiderColors.Border, CircleShape)
                    .clickable(onClick = onAttachClick),
                contentAlignment = Alignment.Center
            ) {
                PlusIcon(color = HeiderColors.TextPrimary, size = 18.dp)
            }

            Spacer(Modifier.width(8.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(HeiderColors.SurfaceElevated)
                    .border(1.dp, HeiderColors.Border, RoundedCornerShape(999.dp))
                    .clickable(onClick = onConfigClick)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = chipText,
                    color = HeiderColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(4.dp))
                ChevronDownIcon(color = HeiderColors.TextSecondary, size = 14.dp)
            }

            Spacer(Modifier.width(8.dp))

            val canSend = state.isBusy ||
                state.prompt.isNotBlank() ||
                (state.mode == CreatorMode.VIDEO && state.videoEngine == VideoEngine.LOCAL_MEDIA3 &&
                    (state.referenceBitmap != null || state.activeImage != null))

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            state.isBusy -> HeiderColors.Red
                            canSend -> HeiderColors.Accent
                            else -> HeiderColors.SurfaceElevated
                        }
                    )
                    .clickable(enabled = canSend, onClick = onSubmit),
                contentAlignment = Alignment.Center
            ) {
                if (state.isBusy) {
                    StopIcon(color = Color.White, size = 14.dp)
                } else {
                    ArrowRightIcon(
                        color = if (canSend) Color.White else HeiderColors.TextMuted,
                        size = 18.dp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickConfigSheet(
    state: HeiderUiState,
    onDismiss: () -> Unit,
    onImageEngine: (ImageEngine) -> Unit,
    onVideoEngine: (VideoEngine) -> Unit,
    onAspect: (AspectPreset) -> Unit,
    onQuantity: (Int) -> Unit,
    onMotion: (LocalMotionMode) -> Unit,
    onDuration: (VideoDurationMode) -> Unit,
    onAudio: (AudioPreference) -> Unit,
    onOpenSettings: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = HeiderColors.Surface,
        contentColor = HeiderColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Opciones de creación",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = HeiderColors.TextPrimary
            )

            if (state.mode == CreatorMode.IMAGE || state.mode == CreatorMode.AGENT) {
                SheetSectionTitle("Motor de imagen")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImageEngine.values().forEach { engine ->
                        SelectChip(
                            label = engine.shortLabel,
                            selected = state.imageEngine == engine,
                            onClick = { onImageEngine(engine) }
                        )
                    }
                }

                SheetSectionTitle("Cantidad")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectChip(label = "×1", selected = state.quantity == 1, onClick = { onQuantity(1) })
                    SelectChip(label = "×2", selected = state.quantity == 2, onClick = { onQuantity(2) })
                }
            }

            if (state.mode == CreatorMode.VIDEO) {
                SheetSectionTitle("Motor de video")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoEngine.values().forEach { engine ->
                        SelectChip(
                            label = engine.shortLabel,
                            selected = state.videoEngine == engine,
                            onClick = { onVideoEngine(engine) }
                        )
                    }
                }

                SheetSectionTitle("Duración")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoDurationMode.values().forEach { d ->
                        SelectChip(
                            label = d.label,
                            selected = state.videoDuration == d,
                            onClick = { onDuration(d) }
                        )
                    }
                }

                if (state.videoEngine == VideoEngine.LOCAL_MEDIA3) {
                    SheetSectionTitle("Movimiento local (Media3)")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LocalMotionMode.values().forEach { m ->
                            SelectChip(
                                label = m.label,
                                selected = state.localMotion == m,
                                onClick = { onMotion(m) }
                            )
                        }
                    }
                }

                if (state.videoEngine == VideoEngine.GOOGLE_VEO) {
                    SheetSectionTitle("Audio (Veo 3)")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AudioPreference.values().forEach { a ->
                            SelectChip(
                                label = a.label,
                                selected = state.audioPreference == a,
                                onClick = { onAudio(a) }
                            )
                        }
                    }
                }
            }

            SheetSectionTitle("Formato")
            val rows = AspectPreset.values().toList().chunked(3)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { chunk ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        chunk.forEach { preset ->
                            SelectChip(
                                label = preset.label,
                                selected = state.aspect == preset,
                                modifier = Modifier.weight(1f),
                                onClick = { onAspect(preset) }
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(HeiderColors.Border)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onOpenSettings) {
                    Text("Configurar claves y modelos", color = HeiderColors.Accent, fontSize = 13.sp)
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = HeiderColors.Accent),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text("Listo", color = Color.White)
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(
    current: AppSettings,
    onDismiss: () -> Unit,
    onSaveAndVerify: (AppSettings) -> Unit,
    onClearKeys: () -> Unit
) {
    var cfAccount by remember(current) { mutableStateOf(current.cloudflareAccountId) }
    var cfToken by remember(current) { mutableStateOf(current.cloudflareApiToken) }
    var cfImgModel by remember(current) { mutableStateOf(current.cloudflareImageModel) }
    var cfAgentModel by remember(current) { mutableStateOf(current.cloudflareAgentModel) }

    var gKey by remember(current) { mutableStateOf(current.googleApiKey) }
    var gImgModel by remember(current) { mutableStateOf(current.googleImageModel) }
    var gVidModel by remember(current) { mutableStateOf(current.googleVideoModel) }

    var backendUrl by remember(current) { mutableStateOf(current.backendBaseUrl) }
    var backendKey by remember(current) { mutableStateOf(current.backendApiKey) }
    var styleRules by remember(current) { mutableStateOf(current.styleRules) }
    var autoRun by remember(current) { mutableStateOf(current.agentAutoRun) }

    var showCfToken by remember { mutableStateOf(false) }
    var showGoogleKey by remember { mutableStateOf(false) }
    var showBackendKey by remember { mutableStateOf(false) }

    var expandGoogle by remember { mutableStateOf(current.googleApiKey.isNotBlank()) }
    var expandBackend by remember { mutableStateOf(current.backendBaseUrl.isNotBlank()) }
    var expandStyle by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = HeiderColors.Surface,
        contentColor = HeiderColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .imePadding()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Ajustes · Modo híbrido",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = HeiderColors.TextPrimary
            )
            Text(
                text = "Se guardan solo en tu teléfono. Nunca pegues claves en GitHub. Al guardar se limpian saltos de línea o comandos curl automáticamente.",
                fontSize = 12.sp,
                color = HeiderColors.TextSecondary,
                lineHeight = 17.sp
            )

            SheetSectionTitle("Cloudflare Workers AI (principal)")
            OutlinedTextField(
                value = cfAccount,
                onValueChange = { cfAccount = it },
                label = { Text("Cloudflare Account ID (32 caracteres)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrect = false
                ),
                colors = heiderFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            SecretField(
                value = cfToken,
                onValueChange = { cfToken = it },
                label = "Cloudflare API Token (cfut_...)",
                visible = showCfToken,
                onToggleVisible = { showCfToken = !showCfToken }
            )
            OutlinedTextField(
                value = cfImgModel,
                onValueChange = { cfImgModel = it },
                label = { Text("Modelo imagen Workers AI") },
                singleLine = true,
                colors = heiderFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = cfAgentModel,
                onValueChange = { cfAgentModel = it },
                label = { Text("Modelo Agente (✦) Workers AI") },
                singleLine = true,
                colors = heiderFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )

            CollapsibleHeader("Google AI Studio opcional (Nano Banana / Veo 3)", expandGoogle) {
                expandGoogle = !expandGoogle
            }
            if (expandGoogle) {
                Text(
                    text = "Requiere API Key con facturación activa en Google AI Studio. Escribe el ID exacto del modelo que te muestre tu panel.",
                    fontSize = 11.5.sp,
                    color = HeiderColors.TextMuted
                )
                SecretField(
                    value = gKey,
                    onValueChange = { gKey = it },
                    label = "Google AI Studio API Key",
                    visible = showGoogleKey,
                    onToggleVisible = { showGoogleKey = !showGoogleKey }
                )
                OutlinedTextField(
                    value = gImgModel,
                    onValueChange = { gImgModel = it },
                    label = { Text("ID modelo imagen (Nano Banana)") },
                    singleLine = true,
                    colors = heiderFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gVidModel,
                    onValueChange = { gVidModel = it },
                    label = { Text("ID modelo video (Veo 3)") },
                    singleLine = true,
                    colors = heiderFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            CollapsibleHeader("Backend privado opcional (FastAPI)", expandBackend) {
                expandBackend = !expandBackend
            }
            if (expandBackend) {
                OutlinedTextField(
                    value = backendUrl,
                    onValueChange = { backendUrl = it },
                    label = { Text("URL backend (https://...)") },
                    singleLine = true,
                    colors = heiderFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                SecretField(
                    value = backendKey,
                    onValueChange = { backendKey = it },
                    label = "Clave privada (X-Heider-Key)",
                    visible = showBackendKey,
                    onToggleVisible = { showBackendKey = !showBackendKey }
                )
            }

            CollapsibleHeader("Estilo natural HEIDER y Agente", expandStyle) {
                expandStyle = !expandStyle
            }
            if (expandStyle) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Agente: generar imagen directo sin pausa",
                        color = HeiderColors.TextPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = autoRun,
                        onCheckedChange = { autoRun = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = HeiderColors.Accent)
                    )
                }
                OutlinedTextField(
                    value = styleRules,
                    onValueChange = { styleRules = it },
                    label = { Text("Reglas base (inglés)") },
                    maxLines = 6,
                    colors = heiderFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        if (confirmClear) {
                            onClearKeys()
                            cfAccount = ""
                            cfToken = ""
                            gKey = ""
                            backendKey = ""
                            confirmClear = false
                        } else {
                            confirmClear = true
                        }
                    }
                ) {
                    Text(
                        text = if (confirmClear) "¿Confirmar borrado?" else "Borrar claves",
                        color = HeiderColors.Red,
                        fontSize = 12.5.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text("Cancelar", color = HeiderColors.TextSecondary)
                }
                Button(
                    onClick = {
                        onSaveAndVerify(
                            AppSettings(
                                cloudflareAccountId = cfAccount,
                                cloudflareApiToken = cfToken,
                                cloudflareImageModel = cfImgModel,
                                cloudflareAgentModel = cfAgentModel,
                                googleApiKey = gKey,
                                googleImageModel = gImgModel,
                                googleVideoModel = gVidModel,
                                backendBaseUrl = backendUrl,
                                backendApiKey = backendKey,
                                styleRules = styleRules,
                                agentAutoRun = autoRun
                            )
                        )
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = HeiderColors.Accent)
                ) {
                    Text("Guardar y probar", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistorySheet(
    items: List<HistoryItem>,
    onDismiss: () -> Unit,
    onSelect: (HistoryItem) -> Unit,
    onDelete: (HistoryItem) -> Unit
) {
    val formatter = remember { SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = HeiderColors.Surface,
        contentColor = HeiderColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Historial local",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = HeiderColors.TextPrimary
            )
            if (items.isEmpty()) {
                Text(
                    text = "Aún no tienes creaciones guardadas en el historial.",
                    color = HeiderColors.TextSecondary,
                    fontSize = 13.5.sp,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                items.forEach { item ->
                    val thumb by produceState<Bitmap?>(initialValue = null, item.imagePath) {
                        value = withContext(Dispatchers.IO) {
                            item.imagePath?.let { path ->
                                val f = File(path)
                                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(HeiderColors.SurfaceElevated)
                            .border(1.dp, HeiderColors.Border, RoundedCornerShape(14.dp))
                            .clickable { onSelect(item) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(HeiderColors.Bg),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb!!.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                if (item.mode == CreatorMode.VIDEO) {
                                    VideoIcon(color = HeiderColors.TextMuted, size = 20.dp)
                                } else {
                                    ImageIcon(color = HeiderColors.TextMuted, size = 20.dp)
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.prompt,
                                color = HeiderColors.TextPrimary,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "${item.engineLabel} · ${item.aspect.shortLabel} · ${formatter.format(Date(item.timestampMs))}",
                                color = HeiderColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable { onDelete(item) },
                            contentAlignment = Alignment.Center
                        ) {
                            CloseIcon(color = HeiderColors.TextMuted, size = 14.dp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SheetSectionTitle(text: String) {
    Text(
        text = text,
        color = HeiderColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp
    )
}

@Composable
private fun SelectChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) HeiderColors.AccentSoft else HeiderColors.SurfaceElevated)
            .border(
                1.dp,
                if (selected) HeiderColors.Accent else HeiderColors.Border,
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) HeiderColors.TextPrimary else HeiderColors.TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CollapsibleHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(HeiderColors.SurfaceElevated)
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = HeiderColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (expanded) "−" else "+",
            color = HeiderColors.TextSecondary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SecretField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrect = false,
            keyboardType = KeyboardType.Password
        ),
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                EyeIcon(color = HeiderColors.TextSecondary, crossed = !visible, size = 18.dp)
            }
        },
        colors = heiderFieldColors(),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun heiderFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = HeiderColors.Accent,
    unfocusedBorderColor = HeiderColors.Border,
    focusedTextColor = HeiderColors.TextPrimary,
    unfocusedTextColor = HeiderColors.TextPrimary,
    focusedLabelColor = HeiderColors.Accent,
    unfocusedLabelColor = HeiderColors.TextSecondary,
    cursorColor = HeiderColors.Accent,
    focusedContainerColor = HeiderColors.Bg.copy(alpha = 0.55f),
    unfocusedContainerColor = HeiderColors.Bg.copy(alpha = 0.35f)
)

// --- Íconos vectoriales nativos (cero dependencia de material-icons-extended) ---

@Composable
private fun ImageIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.085f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(sw, sw),
            size = Size(this.size.width - sw * 2, this.size.height - sw * 2),
            cornerRadius = CornerRadius(this.size.minDimension * 0.18f),
            style = stroke
        )
        drawCircle(
            color = color,
            radius = this.size.minDimension * 0.08f,
            center = Offset(this.size.width * 0.34f, this.size.height * 0.35f)
        )
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.2f, this@Canvas.size.height * 0.78f)
            lineTo(this@Canvas.size.width * 0.44f, this@Canvas.size.height * 0.54f)
            lineTo(this@Canvas.size.width * 0.6f, this@Canvas.size.height * 0.68f)
            lineTo(this@Canvas.size.width * 0.73f, this@Canvas.size.height * 0.52f)
            lineTo(this@Canvas.size.width * 0.85f, this@Canvas.size.height * 0.78f)
        }
        drawPath(path, color = color, style = stroke)
    }
}

@Composable
private fun VideoIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.085f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(sw, this.size.height * 0.24f),
            size = Size(this.size.width * 0.60f, this.size.height * 0.52f),
            cornerRadius = CornerRadius(this.size.minDimension * 0.14f),
            style = stroke
        )
        val lens = Path().apply {
            moveTo(this@Canvas.size.width * 0.69f, this@Canvas.size.height * 0.42f)
            lineTo(this@Canvas.size.width * 0.92f, this@Canvas.size.height * 0.29f)
            lineTo(this@Canvas.size.width * 0.92f, this@Canvas.size.height * 0.71f)
            lineTo(this@Canvas.size.width * 0.69f, this@Canvas.size.height * 0.58f)
            close()
        }
        drawPath(lens, color = color, style = stroke)
    }
}

@Composable
private fun SparkleIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.08f)
            quadraticBezierTo(w * 0.52f, h * 0.46f, w * 0.92f, h * 0.5f)
            quadraticBezierTo(w * 0.52f, h * 0.54f, w * 0.5f, h * 0.92f)
            quadraticBezierTo(w * 0.48f, h * 0.54f, w * 0.08f, h * 0.5f)
            quadraticBezierTo(w * 0.48f, h * 0.46f, w * 0.5f, h * 0.08f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
private fun PlusIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.11f
        drawLine(color, Offset(this.size.width / 2f, this.size.height * 0.18f), Offset(this.size.width / 2f, this.size.height * 0.82f), sw, StrokeCap.Round)
        drawLine(color, Offset(this.size.width * 0.18f, this.size.height / 2f), Offset(this.size.width * 0.82f, this.size.height / 2f), sw, StrokeCap.Round)
    }
}

@Composable
private fun ArrowRightIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.11f
        val midY = this.size.height / 2f
        drawLine(color, Offset(this.size.width * 0.2f, midY), Offset(this.size.width * 0.8f, midY), sw, StrokeCap.Round)
        val head = Path().apply {
            moveTo(this@Canvas.size.width * 0.56f, this@Canvas.size.height * 0.24f)
            lineTo(this@Canvas.size.width * 0.82f, midY)
            lineTo(this@Canvas.size.width * 0.56f, this@Canvas.size.height * 0.76f)
        }
        drawPath(head, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun StopIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        drawRoundRect(
            color = color,
            topLeft = Offset(this.size.width * 0.15f, this.size.height * 0.15f),
            size = Size(this.size.width * 0.7f, this.size.height * 0.7f),
            cornerRadius = CornerRadius(this.size.minDimension * 0.16f)
        )
    }
}

@Composable
private fun UploadIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.1f
        val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(color, Offset(this.size.width / 2f, this.size.height * 0.68f), Offset(this.size.width / 2f, this.size.height * 0.16f), sw, StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(this@Canvas.size.width * 0.28f, this@Canvas.size.height * 0.36f)
            lineTo(this@Canvas.size.width / 2f, this@Canvas.size.height * 0.14f)
            lineTo(this@Canvas.size.width * 0.72f, this@Canvas.size.height * 0.36f)
        }
        drawPath(arrow, color, style = stroke)
        val tray = Path().apply {
            moveTo(this@Canvas.size.width * 0.16f, this@Canvas.size.height * 0.68f)
            lineTo(this@Canvas.size.width * 0.16f, this@Canvas.size.height * 0.86f)
            lineTo(this@Canvas.size.width * 0.84f, this@Canvas.size.height * 0.86f)
            lineTo(this@Canvas.size.width * 0.84f, this@Canvas.size.height * 0.68f)
        }
        drawPath(tray, color, style = stroke)
    }
}

@Composable
private fun CloseIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.13f
        val pad = this.size.minDimension * 0.2f
        drawLine(color, Offset(pad, pad), Offset(this.size.width - pad, this.size.height - pad), sw, StrokeCap.Round)
        drawLine(color, Offset(this.size.width - pad, pad), Offset(pad, this.size.height - pad), sw, StrokeCap.Round)
    }
}

@Composable
private fun ChevronDownIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.13f
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.22f, this@Canvas.size.height * 0.36f)
            lineTo(this@Canvas.size.width / 2f, this@Canvas.size.height * 0.66f)
            lineTo(this@Canvas.size.width * 0.78f, this@Canvas.size.height * 0.36f)
        }
        drawPath(path, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun RefreshIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.095f
        val pad = this.size.minDimension * 0.16f
        drawArc(
            color = color,
            startAngle = 35f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = Size(this.size.width - pad * 2, this.size.height - pad * 2),
            style = Stroke(sw, cap = StrokeCap.Round)
        )
        val tip = Path().apply {
            moveTo(this@Canvas.size.width * 0.68f, this@Canvas.size.height * 0.14f)
            lineTo(this@Canvas.size.width * 0.86f, this@Canvas.size.height * 0.28f)
            lineTo(this@Canvas.size.width * 0.64f, this@Canvas.size.height * 0.38f)
        }
        drawPath(tip, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun HistoryIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.095f
        val pad = this.size.minDimension * 0.15f
        drawCircle(
            color = color,
            radius = (this.size.minDimension - pad * 2) / 2f,
            center = center,
            style = Stroke(sw)
        )
        drawLine(color, center, Offset(center.x, center.y - this.size.height * 0.2f), sw, StrokeCap.Round)
        drawLine(color, center, Offset(center.x + this.size.width * 0.16f, center.y + this.size.height * 0.08f), sw, StrokeCap.Round)
    }
}

@Composable
private fun SettingsIcon(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.095f
        val outerR = this.size.minDimension * 0.42f
        val innerR = this.size.minDimension * 0.24f
        drawCircle(color, radius = outerR * 0.72f, center = center, style = Stroke(sw))
        drawCircle(color, radius = innerR * 0.62f, center = center, style = Stroke(sw * 0.9f))
        for (i in 0 until 8) {
            val angle = i * (Math.PI / 4.0)
            val x1 = center.x + (outerR * 0.72f * kotlin.math.cos(angle)).toFloat()
            val y1 = center.y + (outerR * 0.72f * kotlin.math.sin(angle)).toFloat()
            val x2 = center.x + (outerR * kotlin.math.cos(angle)).toFloat()
            val y2 = center.y + (outerR * kotlin.math.sin(angle)).toFloat()
            drawLine(color, Offset(x1, y1), Offset(x2, y2), sw * 1.15f, StrokeCap.Round)
        }
    }
}

@Composable
private fun EyeIcon(color: Color, crossed: Boolean, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = this.size.minDimension * 0.095f
        val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.08f, center.y)
            quadraticBezierTo(center.x, this@Canvas.size.height * 0.12f, this@Canvas.size.width * 0.92f, center.y)
            quadraticBezierTo(center.x, this@Canvas.size.height * 0.88f, this@Canvas.size.width * 0.08f, center.y)
            close()
        }
        drawPath(path, color, style = stroke)
        drawCircle(color, radius = this.size.minDimension * 0.14f, center = center, style = stroke)
        if (crossed) {
            drawLine(
                color,
                Offset(this.size.width * 0.16f, this.size.height * 0.84f),
                Offset(this.size.width * 0.84f, this.size.height * 0.16f),
                sw,
                StrokeCap.Round
            )
        }
    }
}

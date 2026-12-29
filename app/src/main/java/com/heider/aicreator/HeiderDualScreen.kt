package com.heider.aicreator

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File

private val BgDark = Color(0xFF0B1120)
private val CardDark = Color(0xFF162036)
private val AccentBlue = Color(0xFF3B82F6)
private val StatusGreen = Color(0xFF22C55E)
private val StatusAmber = Color(0xFFF59E0B)
private val TextMuted = Color(0xFF94A3B8)

@Composable
fun HeiderDualScreen(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.generateFromGalleryImage(uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Encabezado
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "HEIDER AI CREATOR",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (state.isReady) StatusGreen else StatusAmber)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = state.statusText,
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
            Row {
                IconButton(onClick = { viewModel.checkConnection() }) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Probar conexión",
                        tint = Color.White
                    )
                }
                IconButton(onClick = { viewModel.openSettings() }) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Ajustes",
                        tint = Color.White
                    )
                }
            }
        }

        // Avisos
        state.errorMessage?.let { msg ->
            Spacer(modifier = Modifier.height(8.dp))
            StatusBanner(
                text = msg,
                bgColor = Color(0xFF451A1A),
                onClose = { viewModel.clearMessages() }
            )
        }
        state.infoMessage?.let { msg ->
            Spacer(modifier = Modifier.height(8.dp))
            StatusBanner(
                text = msg,
                bgColor = Color(0xFF14352A),
                onClose = { viewModel.clearMessages() }
            )
        }

        // Zona central
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                state.isLoading -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = AccentBlue)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = state.progressMessage ?: "Procesando...",
                            color = Color.White,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                state.generatedVideoFile != null -> {
                    val videoFile = state.generatedVideoFile!!
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        val ratio = state.selectedFormat.width.toFloat() /
                            state.selectedFormat.height.toFloat()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .aspectRatio(ratio.coerceIn(0.55f, 1.8f))
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black)
                        ) {
                            LocalVideoPreview(videoFile = videoFile)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.saveImage() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Guardar foto", color = Color.White, maxLines = 1)
                            }
                            Button(
                                onClick = { viewModel.saveVideo() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Guardar 15s", maxLines = 1)
                            }
                        }
                    }
                }
                else -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = "Un solo prompt crea la imagen natural y el video de 15 s al mismo tiempo.",
                            color = Color.White,
                            fontSize = 15.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Funciona con datos móviles y Wi-Fi (Cloudflare en Ajustes) o con cualquier foto de tu galería.",
                            color = TextMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedButton(onClick = { pickImageLauncher.launch("image/*") }) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = Color.White
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Elegir foto de galería", color = Color.White)
                        }
                    }
                }
            }
        }

        // Selector de los 6 formatos
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AspectFormat.values().forEach { format ->
                val selected = format == state.selectedFormat
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) AccentBlue else CardDark,
                    modifier = Modifier
                        .border(
                            width = 1.dp,
                            color = if (selected) AccentBlue else Color(0xFF334155),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { viewModel.selectFormat(format) }
                ) {
                    Text(
                        text = format.label,
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Barra inferior de prompt
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = CardDark,
                modifier = Modifier.size(44.dp)
            ) {
                IconButton(onClick = { pickImageLauncher.launch("image/*") }) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Foto de galería",
                        tint = Color.White
                    )
                }
            }
            OutlinedTextField(
                value = state.prompt,
                onValueChange = { viewModel.updatePrompt(it) },
                placeholder = { Text("Describe tu escena...") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = AccentBlue,
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedPlaceholderColor = TextMuted,
                    unfocusedPlaceholderColor = TextMuted,
                    cursorColor = AccentBlue
                ),
                modifier = Modifier.weight(1f),
                maxLines = 3
            )
            Button(
                onClick = { viewModel.generateFromPrompt() },
                enabled = !state.isLoading,
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text("Crear 15s", maxLines = 1)
            }
        }
    }

    if (state.showSettings) {
        HybridSettingsDialog(
            initialAccountId = state.cfAccountId,
            initialToken = state.cfApiToken,
            initialModel = state.cfModel,
            initialServerUrl = state.serverUrl,
            initialApiKey = state.apiKey,
            onDismiss = { viewModel.closeSettings() },
            onSave = { acc, tok, mod, url, key ->
                viewModel.saveAndTestSettings(acc, tok, mod, url, key)
            }
        )
    }
}

@Composable
private fun StatusBanner(
    text: String,
    bgColor: Color,
    onClose: () -> Unit
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cerrar",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun LocalVideoPreview(videoFile: File) {
    val context = LocalContext.current
    val exoPlayer = remember(videoFile.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
                useController = true
            }
        },
        update = { it.player = exoPlayer },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun HybridSettingsDialog(
    initialAccountId: String,
    initialToken: String,
    initialModel: String,
    initialServerUrl: String,
    initialApiKey: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit
) {
    var cfAccountId by remember { mutableStateOf(initialAccountId) }
    var cfApiToken by remember { mutableStateOf(initialToken) }
    var cfModel by remember { mutableStateOf(initialModel) }
    var serverUrl by remember { mutableStateOf(initialServerUrl) }
    var apiKey by remember { mutableStateOf(initialApiKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajustes · Modo híbrido") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Se guardan solo en tu teléfono. Nunca pegues claves en GitHub.",
                    fontSize = 12.sp,
                    color = TextMuted
                )
                OutlinedTextField(
                    value = cfAccountId,
                    onValueChange = { cfAccountId = it },
                    label = { Text("Cloudflare Account ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cfApiToken,
                    onValueChange = { cfApiToken = it },
                    label = { Text("Cloudflare API Token") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cfModel,
                    onValueChange = { cfModel = it },
                    label = { Text("Modelo Workers AI") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Backend opcional (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Clave privada opcional (X-Heider-Key)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
        confirmButton = {
            Button(onClick = { onSave(cfAccountId, cfApiToken, cfModel, serverUrl, apiKey) }) {
                Text("Guardar y probar")
            }
        }
    )
}

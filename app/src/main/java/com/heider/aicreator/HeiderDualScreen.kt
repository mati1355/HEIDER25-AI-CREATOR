package com.heider.aicreator

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage

private val BgDark = Color(0xFF0A1224)
private val CardDark = Color(0xFF13203B)
private val AccentBlue = Color(0xFF1E88E5)
private val LightBlue = Color(0xFF64B5F6)
private val MutedText = Color(0xFFB0C4DE)
private val OkGreen = Color(0xFF4CAF50)
private val ErrRed = Color(0xFFEF5350)

@Composable
fun HeiderDualScreen(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var prompt by remember { mutableStateOf("") }
    var ratio by remember { mutableStateOf("9:16") }
    var audioModo by remember { mutableStateOf("ambiente") }
    var estiloNatural by remember { mutableStateOf(true) }

    var verAjustes by remember { mutableStateOf(false) }
    var verHistorial by remember { mutableStateOf(false) }
    var imagenZoomUrl by remember { mutableStateOf<String?>(null) }

    // Lista de todos los formatos disponibles
    val formatosDisponibles = listOf(
        "9:16" to "9:16 Reels",
        "3:4" to "3:4 Retrato",
        "4:5" to "4:5 Social",
        "1:1" to "1:1 Cuadrado",
        "16:9" to "16:9 Cine",
        "2:3" to "2:3 Poster"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Cabecera
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "HEIDER AI CREATOR",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (state.conectado) OkGreen else ErrRed)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.conectado) {
                            "Ilimitado · Sin planes · ${state.engineMode.uppercase()}"
                        } else {
                            "Sin conexión · Toca Ajustes"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = LightBlue
                    )
                }
            }
            IconButton(onClick = { viewModel.probarConexionYCargar() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Actualizar", tint = LightBlue)
            }
            IconButton(onClick = { verHistorial = true }) {
                Icon(Icons.Default.History, contentDescription = "Historial", tint = LightBlue)
            }
            IconButton(onClick = { verAjustes = true }) {
                Icon(Icons.Default.Settings, contentDescription = "Servidor", tint = LightBlue)
            }
        }

        state.mensajeEstado?.let { msg ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                color = CardDark,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = msg,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.limpiarMensaje() }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = MutedText, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Área principal Dual
        val job = state.jobActual
        if (job != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                colors = CardDefaults.cardColors(containerColor = CardDark),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "\"${job.prompt}\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            fontStyle = FontStyle.Italic,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = if (job.completado) OkGreen.copy(alpha = 0.2f) else AccentBlue.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (job.completado) "Dual listo (${job.ratio})" else "${job.progreso}%",
                                color = if (job.completado) OkGreen else LightBlue,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (!job.completado && !job.conError) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (job.progreso / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = AccentBlue,
                            trackColor = BgDark
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Columna Imagen Base
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "IMAGEN BASE",
                                style = MaterialTheme.typography.labelSmall,
                                color = LightBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BgDark)
                                    .clickable(enabled = job.imagenUrl != null) {
                                        job.imagenUrl?.let { imagenZoomUrl = viewModel.urlCompleta(it) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                val imgRel = job.imagenUrl
                                if (imgRel != null) {
                                    AsyncImage(
                                        model = viewModel.urlCompleta(imgRel),
                                        contentDescription = "Imagen base",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    IconButton(
                                        onClick = {
                                            viewModel.descargarArchivo(imgRel, "heider_${job.jobId}.png", "image/png")
                                        },
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(4.dp)
                                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                                            .size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = "Bajar imagen", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                } else if (job.conError) {
                                    Text("Error", color = ErrRed, style = MaterialTheme.typography.labelMedium)
                                } else {
                                    CircularProgressIndicator(color = LightBlue, modifier = Modifier.size(28.dp))
                                }
                            }
                        }

                        // Columna Video 15s
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VIDEO 15 SEGUNDOS",
                                style = MaterialTheme.typography.labelSmall,
                                color = LightBlue,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BgDark),
                                contentAlignment = Alignment.Center
                            ) {
                                val vidRel = job.videoUrl
                                if (vidRel != null) {
                                    VideoPlayerView(
                                        videoUrl = viewModel.urlCompleta(vidRel),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Text(
                                        text = "0:15",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                } else if (job.conError) {
                                    Text(
                                        text = job.errorMsg ?: "Error generando video",
                                        color = ErrRed,
                                        style = MaterialTheme.typography.labelSmall,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(8.dp)
                                    ) {
                                        CircularProgressIndicator(color = LightBlue, modifier = Modifier.size(28.dp))
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = job.estadoTexto,
                                            color = MutedText,
                                            style = MaterialTheme.typography.labelSmall,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (job.completado) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.descargarAmbos(job) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Descargar ambos")
                            }
                            OutlinedButton(
                                onClick = { viewModel.compartir(context, job) },
                                modifier = Modifier.weight(1f),
                                border = BorderStroke(1.dp, LightBlue)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, tint = LightBlue, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Compartir", color = LightBlue)
                            }
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Un solo prompt crea la imagen natural y el video de 15 s al mismo tiempo.\nTodos los formatos incluidos · Sin créditos ni planes.",
                    color = MutedText,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Opciones rápidas de todos los formatos
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(formatosDisponibles) { (valRatio, etiqueta) ->
                FilterChip(
                    selected = ratio == valRatio,
                    onClick = { ratio = valRatio },
                    label = { Text(etiqueta) }
                )
            }
            item { Spacer(Modifier.width(6.dp)) }
            items(
                listOf(
                    "ambiente" to "Ambiente",
                    "sin_audio" to "Sin audio",
                    "voz" to "Voz"
                )
            ) { (valor, etiqueta) ->
                FilterChip(
                    selected = audioModo == valor,
                    onClick = { audioModo = valor },
                    label = { Text(etiqueta) }
                )
            }
            item {
                FilterChip(
                    selected = estiloNatural,
                    onClick = { estiloNatural = !estiloNatural },
                    label = { Text(if (estiloNatural) "Natural real" else "Libre") }
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // Barra única de prompt
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = { Text("Describe tu escena (foto + 15s)...") },
                modifier = Modifier.weight(1f),
                maxLines = 2,
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentBlue,
                    unfocusedBorderColor = CardDark,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = CardDark,
                    unfocusedContainerColor = CardDark,
                    focusedPlaceholderColor = MutedText,
                    unfocusedPlaceholderColor = MutedText,
                    cursorColor = LightBlue
                )
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    viewModel.generarDual(prompt, ratio, audioModo, estiloNatural)
                },
                enabled = !state.enviando && prompt.isNotBlank(),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                modifier = Modifier.height(52.dp)
            ) {
                Text(if (state.enviando) "..." else "Crear 15s")
            }
        }
    }

    // Diálogo de ajustes del servidor
    if (verAjustes) {
        var urlEdit by remember { mutableStateOf(state.serverUrl) }
        var keyEdit by remember { mutableStateOf(state.apiKey) }
        AlertDialog(
            onDismissRequest = { verAjustes = false },
            containerColor = CardDark,
            title = { Text("Servidor propio (sin planes)", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = urlEdit,
                        onValueChange = { urlEdit = it },
                        label = { Text("URL o IP del backend") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    OutlinedTextField(
                        value = keyEdit,
                        onValueChange = { keyEdit = it },
                        label = { Text("Clave privada opcional (X-Heider-Key)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    Text(
                        text = "Ejemplo LAN: http://192.168.1.50:8000",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedText
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.guardarConfiguracion(urlEdit, keyEdit)
                    verAjustes = false
                }) {
                    Text("Guardar y probar")
                }
            },
            dismissButton = {
                TextButton(onClick = { verAjustes = false }) { Text("Cancelar", color = MutedText) }
            }
        )
    }

    // Diálogo de historial ilimitado
    if (verHistorial) {
        AlertDialog(
            onDismissRequest = { verHistorial = false },
            containerColor = CardDark,
            title = { Text("Historial (${state.historial.size})", color = Color.White) },
            text = {
                if (state.historial.isEmpty()) {
                    Text("Aún no hay creaciones guardadas.", color = MutedText)
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                    ) {
                        items(state.historial, key = { it.jobId }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.seleccionarJob(item)
                                        verHistorial = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.prompt,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = "${item.ratio} · ${item.estadoTexto}",
                                        color = MutedText,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                IconButton(onClick = { viewModel.borrarJob(item.jobId) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Borrar", tint = ErrRed)
                                }
                            }
                            HorizontalDivider(color = BgDark)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { verHistorial = false }) { Text("Cerrar", color = LightBlue) }
            }
        )
    }

    // Vista ampliada de imagen base
    imagenZoomUrl?.let { url ->
        Dialog(
            onDismissRequest = { imagenZoomUrl = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { imagenZoomUrl = null }
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "Vista previa",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                IconButton(
                    onClick = { imagenZoomUrl = null },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
                }
            }
        }
    }
}

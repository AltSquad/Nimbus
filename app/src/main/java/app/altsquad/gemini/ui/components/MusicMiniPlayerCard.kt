package app.altsquad.gemini.ui.components

import android.content.ContentValues
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.altsquad.gemini.data.GeneratedVideo
import app.altsquad.gemini.network.GeminiWebMediaBridge
import coil.ImageLoader
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

private fun formatMillisCompact(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

private fun formatFileSizeCompact(bytes: Long): String {
    if (bytes <= 0L) return ""
    return when {
        bytes >= 1024L * 1024L -> String.format(Locale("ru"), "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale("ru"), "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

private fun sha1Short(input: String): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
    return digest.take(10).joinToString("") { "%02x".format(it) }
}

private suspend fun fetchAuthenticatedAudioToCache(
    client: OkHttpClient,
    cacheDir: File,
    track: GeneratedVideo
): File = withContext(Dispatchers.IO) {
    val dir = File(cacheDir, "music_cache").apply { mkdirs() }
    val ext = when {
        track.fileName.endsWith(".mp3", ignoreCase = true) || track.url.contains(".mp3", ignoreCase = true) -> ".mp3"
        track.fileName.endsWith(".m4a", ignoreCase = true) -> ".m4a"
        else -> ".mp4"
    }
    val outFile = File(dir, "track_${sha1Short(track.url)}$ext")
    if (outFile.exists() && outFile.length() > 4096L) {
        return@withContext outFile
    }
    val tmp = File(dir, "tmp_${sha1Short(track.url)}$ext")
    val req = Request.Builder()
        .url(track.url)
        .get()
        .header("Referer", "https://gemini.google.com/")
        .build()
    var okHttpSuccess = false
    var lastError: Throwable? = null
    try {
        client.newCall(req).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
            if (resp.isSuccessful && !contentType.startsWith("text/html")) {
                val body = resp.body
                if (body != null) {
                    body.byteStream().use { input ->
                        FileOutputStream(tmp).use { output ->
                            input.copyTo(output)
                        }
                    }
                    if (tmp.length() >= 1024L) {
                        okHttpSuccess = true
                    } else {
                        tmp.delete()
                        lastError = IllegalStateException("Audio file too small")
                    }
                } else {
                    lastError = IllegalStateException("Empty audio body")
                }
            } else {
                lastError = IllegalStateException(
                    if (!resp.isSuccessful) "HTTP ${resp.code}" else "Unexpected HTML response"
                )
            }
        }
    } catch (t: Throwable) {
        if (t is CancellationException) throw t
        tmp.delete()
        lastError = t
    }

    if (!okHttpSuccess) {
        tmp.delete()
        val bridgeOk = GeminiWebMediaBridge.downloadToFile(track.url, tmp)
        if (!bridgeOk || tmp.length() < 1024L) {
            tmp.delete()
            throw (lastError ?: IllegalStateException("WebView audio download failed"))
        }
    }

    if (tmp.length() < 1024L) {
        tmp.delete()
        throw IllegalStateException("Audio file too small")
    }
    if (outFile.exists()) outFile.delete()
    if (!tmp.renameTo(outFile)) {
        tmp.copyTo(outFile, overwrite = true)
        tmp.delete()
    }
    outFile
}

@Composable
fun MusicMiniPlayerCard(
    track: GeneratedVideo,
    imageLoader: ImageLoader,
    httpClient: OkHttpClient,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var localFile by remember(track.url) { mutableStateOf<File?>(null) }
    var fileSizeBytes by remember(track.url) { mutableLongStateOf(0L) }
    var isLoadingAudio by remember(track.url) { mutableStateOf(false) }
    var loadError by remember(track.url) { mutableStateOf<String?>(null) }
    var isPlaying by remember(track.url) { mutableStateOf(false) }
    var durationMs by remember(track.url) { mutableIntStateOf((track.durationSeconds ?: 0) * 1000) }
    var positionMs by remember(track.url) { mutableIntStateOf(0) }
    var isUserSeeking by remember(track.url) { mutableStateOf(false) }
    var seekFraction by remember(track.url) { mutableFloatStateOf(0f) }
    var playerRef by remember(track.url) { mutableStateOf<MediaPlayer?>(null) }
    var showOverflowMenu by remember(track.url) { mutableStateOf(false) }

    val displayTitle = remember(track.title, track.fileName) {
        track.title?.takeIf { it.isNotBlank() }
            ?: track.fileName
                .substringBeforeLast('.')
                .replace('_', ' ')
                .replace('-', ' ')
                .trim()
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "Сгенерированный трек" }
    }

    LaunchedEffect(context) {
        GeminiWebMediaBridge.init(context)
    }

    // Check if already cached to show file size immediately
    LaunchedEffect(track.url) {
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "music_cache")
            val ext = when {
                track.fileName.endsWith(".mp3", ignoreCase = true) || track.url.contains(".mp3", ignoreCase = true) -> ".mp3"
                track.fileName.endsWith(".m4a", ignoreCase = true) -> ".m4a"
                else -> ".mp4"
            }
            val existing = File(dir, "track_${sha1Short(track.url)}$ext")
            if (existing.exists() && existing.length() > 4096L) {
                localFile = existing
                fileSizeBytes = existing.length()
            }
        }
    }

    DisposableEffect(track.url) {
        onDispose {
            runCatching {
                playerRef?.stop()
                playerRef?.release()
            }
            playerRef = null
            isPlaying = false
        }
    }

    LaunchedEffect(isPlaying, playerRef) {
        while (isPlaying) {
            val mp = playerRef
            if (mp != null) {
                runCatching {
                    val pos = mp.currentPosition
                    val dur = mp.duration.coerceAtLeast(durationMs)
                    if (dur > 0) durationMs = dur
                    positionMs = pos
                    if (!isUserSeeking && dur > 0) {
                        seekFraction = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    }
                }
            }
            delay(80)
        }
    }

    fun prepareAndPlay() {
        val existing = playerRef
        if (existing != null) {
            runCatching {
                if (existing.isPlaying) {
                    existing.pause()
                    isPlaying = false
                } else {
                    existing.start()
                    isPlaying = true
                }
            }
            return
        }
        if (isLoadingAudio) return
        scope.launch {
            isLoadingAudio = true
            loadError = null
            try {
                GeminiWebMediaBridge.init(context)
                val cached = localFile ?: fetchAuthenticatedAudioToCache(httpClient, context.cacheDir, track).also {
                    localFile = it
                    fileSizeBytes = it.length()
                }
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    setDataSource(cached.absolutePath)
                    setOnErrorListener { player, what, extra ->
                        runCatching { player.release() }
                        if (playerRef === player) {
                            playerRef = null
                        }
                        isPlaying = false
                        loadError = "Ошибка воспроизведения ($what/$extra). Нажмите для повтора"
                        true
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        positionMs = 0
                        seekFraction = 0f
                    }
                    prepare()
                    start()
                }
                playerRef = mp
                durationMs = mp.duration.coerceAtLeast(durationMs)
                isPlaying = true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                runCatching { playerRef?.release() }
                playerRef = null
                isPlaying = false
                if (localFile != null) {
                    runCatching { localFile?.delete() }
                    localFile = null
                    fileSizeBytes = 0L
                }
                loadError = "Ошибка загрузки (${e.message ?: "сеть"}). Нажмите для повтора"
            } finally {
                isLoadingAudio = false
            }
        }
    }

    fun saveToDownloads() {
        scope.launch {
            try {
                GeminiWebMediaBridge.init(context)
                val cached = localFile ?: fetchAuthenticatedAudioToCache(httpClient, context.cacheDir, track).also {
                    localFile = it
                    fileSizeBytes = it.length()
                }
                val fileName = track.fileName.ifBlank { "nimbus_music.mp3" }
                withContext(Dispatchers.IO) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(MediaStore.Downloads.MIME_TYPE, if (fileName.endsWith(".mp3", true)) "audio/mpeg" else "audio/mp4")
                            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Nimbus")
                        }
                        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        if (uri != null) {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                cached.inputStream().use { inp -> inp.copyTo(out) }
                            }
                        }
                    } else {
                        val outDir = File(
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                            "Nimbus"
                        ).apply { mkdirs() }
                        cached.copyTo(File(outDir, fileName), overwrite = true)
                    }
                }
                Toast.makeText(context, "Сохранено в Загрузки/Nimbus", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Ошибка сохранения: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val containerColor = MaterialTheme.colorScheme.primaryContainer
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    val activeTrackColor = MaterialTheme.colorScheme.onPrimaryContainer
    val inactiveTrackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.68f)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Circular album cover with overlaid Play/Pause control
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(contentColor.copy(alpha = 0.88f))
                    .clickable { prepareAndPlay() },
                contentAlignment = Alignment.Center
            ) {
                if (!track.coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = track.coverUrl,
                        imageLoader = imageLoader,
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.36f))
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.18f),
                        modifier = Modifier.size(30.dp)
                    )
                }

                if (isLoadingAudio) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.4.dp,
                        color = Color.White
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Middle: Title, MD3 Expressive wavy seek bar, duration & file size
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp
                    ),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                ExpressiveWavySeekBar(
                    progress = seekFraction,
                    isPlaying = isPlaying,
                    activeColor = activeTrackColor,
                    inactiveColor = inactiveTrackColor,
                    onSeekStart = { frac ->
                        isUserSeeking = true
                        seekFraction = frac
                        if (durationMs > 0) positionMs = (frac * durationMs).toInt()
                    },
                    onSeekChange = { frac ->
                        seekFraction = frac
                        if (durationMs > 0) positionMs = (frac * durationMs).toInt()
                    },
                    onSeekEnd = { frac ->
                        isUserSeeking = false
                        seekFraction = frac
                        val mp = playerRef
                        if (mp != null && durationMs > 0) {
                            runCatching { mp.seekTo((frac * durationMs).toInt()) }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                )

                val metaText = buildString {
                    if (loadError != null) {
                        append(loadError)
                    } else {
                        append(formatMillisCompact(positionMs))
                        append(" / ")
                        append(formatMillisCompact(durationMs))
                        val sizeStr = formatFileSizeCompact(fileSizeBytes)
                        if (sizeStr.isNotEmpty()) {
                            append(" · ")
                            append(sizeStr)
                        }
                    }
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    color = if (loadError != null) MaterialTheme.colorScheme.error else contentColor.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (loadError != null) {
                        Modifier.clickable { prepareAndPlay() }
                    } else {
                        Modifier
                    }
                )
            }

            // Right: Overflow menu (Download / Share)
            Box {
                IconButton(
                    onClick = { showOverflowMenu = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Действия с треком",
                        tint = contentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Скачать") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            showOverflowMenu = false
                            saveToDownloads()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Поделиться") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            showOverflowMenu = false
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, displayTitle)
                                putExtra(Intent.EXTRA_TEXT, "$displayTitle\n${track.url}")
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Поделиться треком"))
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpressiveWavySeekBar(
    progress: Float,
    isPlaying: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    onSeekStart: (Float) -> Unit,
    onSeekChange: (Float) -> Unit,
    onSeekEnd: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val waveAmplitudeFraction by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "wave_amp"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "wave_phase_transition")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    var latestProgress by remember { mutableFloatStateOf(progress) }
    latestProgress = progress

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekStart(frac)
                    onSeekEnd(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekStart(frac)
                    },
                    onDragEnd = {
                        onSeekEnd(latestProgress)
                    },
                    onDragCancel = {
                        onSeekEnd(latestProgress)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestProgress = frac
                        onSeekChange(frac)
                    }
                )
            }
    ) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val strokePx = 3.2.dp.toPx()
        val thumbHalfHeight = 6.5.dp.toPx()
        val thumbGap = 6.dp.toPx()
        val maxAmp = 3.2.dp.toPx() * waveAmplitudeFraction
        val wavelengthPx = 18.dp.toPx()

        val clampedProgress = progress.coerceIn(0f, 1f)
        val thumbX = (w * clampedProgress).coerceIn(strokePx, w - strokePx)

        // Active (played) segment on the left: animated sine wave when playing, straight line when paused
        val activeEndX = (thumbX - thumbGap).coerceAtLeast(0f)
        if (activeEndX > 2f) {
            if (maxAmp > 0.25f) {
                val path = Path()
                val step = 2.5f
                var x = 0f
                var first = true
                while (x <= activeEndX) {
                    val envelope = if (x > activeEndX - 6f) {
                        ((activeEndX - x) / 6f).coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    val y = cy + sin((x / wavelengthPx) * (2.0 * PI) - wavePhase).toFloat() * maxAmp * envelope
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                    x += step
                }
                drawPath(
                    path = path,
                    color = activeColor,
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            } else {
                drawLine(
                    color = activeColor,
                    start = Offset(0f, cy),
                    end = Offset(activeEndX, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }
        }

        // Vertical pill thumb (|)
        drawLine(
            color = activeColor,
            start = Offset(thumbX, cy - thumbHalfHeight),
            end = Offset(thumbX, cy + thumbHalfHeight),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Inactive (unplayed) straight segment on the right
        val inactiveStartX = (thumbX + thumbGap).coerceAtMost(w)
        if (w - inactiveStartX > 2f) {
            drawLine(
                color = inactiveColor,
                start = Offset(inactiveStartX, cy),
                end = Offset(w, cy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
    }
}

package app.altsquad.gemini.ui.components

import android.content.ContentValues
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.altsquad.gemini.data.GeneratedVideo
import coil.ImageLoader
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

private fun formatMillis(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return "%02d:%02d".format(mins, secs)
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
    val req = Request.Builder()
        .url(track.url)
        .get()
        .header("Referer", "https://gemini.google.com/")
        .build()
    client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) {
            throw IllegalStateException("HTTP ${resp.code}")
        }
        val body = resp.body ?: throw IllegalStateException("Empty audio body")
        val tmp = File(dir, "tmp_${sha1Short(track.url)}$ext")
        body.byteStream().use { input ->
            FileOutputStream(tmp).use { output ->
                input.copyTo(output)
            }
        }
        if (tmp.length() < 1024L) {
            tmp.delete()
            throw IllegalStateException("Audio file too small")
        }
        if (outFile.exists()) outFile.delete()
        tmp.renameTo(outFile)
        outFile
    }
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
    var isLoadingAudio by remember(track.url) { mutableStateOf(false) }
    var loadError by remember(track.url) { mutableStateOf<String?>(null) }
    var isPlaying by remember(track.url) { mutableStateOf(false) }
    var isMuted by remember(track.url) { mutableStateOf(false) }
    var durationMs by remember(track.url) { mutableIntStateOf((track.durationSeconds ?: 0) * 1000) }
    var positionMs by remember(track.url) { mutableIntStateOf(0) }
    var isUserSeeking by remember(track.url) { mutableStateOf(false) }
    var seekFraction by remember(track.url) { mutableFloatStateOf(0f) }
    var playerRef by remember(track.url) { mutableStateOf<MediaPlayer?>(null) }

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
            delay(200)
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
                val cached = localFile ?: fetchAuthenticatedAudioToCache(httpClient, context.cacheDir, track).also {
                    localFile = it
                }
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .build()
                    )
                    setDataSource(cached.absolutePath)
                    setOnCompletionListener {
                        isPlaying = false
                        positionMs = 0
                        seekFraction = 0f
                    }
                    prepare()
                    if (isMuted) setVolume(0f, 0f)
                    start()
                }
                playerRef = mp
                durationMs = mp.duration.coerceAtLeast(durationMs)
                isPlaying = true
            } catch (e: Exception) {
                loadError = "Не удалось загрузить трек (${e.message ?: "ошибка"})"
            } finally {
                isLoadingAudio = false
            }
        }
    }

    fun saveToDownloads() {
        scope.launch {
            try {
                val cached = localFile ?: fetchAuthenticatedAudioToCache(httpClient, context.cacheDir, track).also {
                    localFile = it
                }
                val fileName = track.fileName.ifBlank { "nimbus_music.mp3" }
                withContext(Dispatchers.IO) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(MediaStore.Downloads.MIME_TYPE, if (fileName.endsWith(".mp3")) "audio/mpeg" else "audio/mp4")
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

    val playCornerRadius by animateDpAsState(
        targetValue = if (isPlaying) 20.dp else 32.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "play_morph"
    )

    val cardShape = RoundedCornerShape(28.dp)
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(cardShape)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Album cover art with rich Monet gradient fallback
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.secondaryContainer,
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        )
                    )
            )

            if (!track.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = track.coverUrl,
                    imageLoader = imageLoader,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.25f),
                    modifier = Modifier
                        .size(96.dp)
                        .align(Alignment.Center)
                )
            }

            // Soft bottom scrim for legible title & seek bar
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.22f),
                            0.45f to Color.Transparent,
                            0.72f to Color.Black.copy(alpha = 0.56f),
                            1f to Color.Black.copy(alpha = 0.84f)
                        )
                    )
            )

            // Top-right circular download & share actions
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { saveToDownloads() },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    contentColor = Color.White,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = "Скачать трек",
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Surface(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, displayTitle)
                            putExtra(Intent.EXTRA_TEXT, "$displayTitle\n${track.url}")
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, "Поделиться треком"))
                        }
                    },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    contentColor = Color.White,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = "Поделиться треком",
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            // Centered MD3 Expressive morphing Play/Pause button
            Surface(
                onClick = { prepareAndPlay() },
                shape = RoundedCornerShape(playCornerRadius),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isLoadingAudio) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.6.dp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }

            // Bottom track title, timestamp pill, mute button, and expressive seek bar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.2.sp
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (loadError != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = loadError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.errorContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.52f)
                    ) {
                        Text(
                            text = "${formatMillis(positionMs)} / ${formatMillis(durationMs)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Surface(
                        onClick = {
                            isMuted = !isMuted
                            val vol = if (isMuted) 0f else 1f
                            runCatching { playerRef?.setVolume(vol, vol) }
                        },
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                        contentColor = Color.White,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = if (isMuted) "Включить звук" else "Выключить звук",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Slider(
                    value = seekFraction,
                    onValueChange = { frac ->
                        isUserSeeking = true
                        seekFraction = frac
                        if (durationMs > 0) {
                            positionMs = (frac * durationMs).toInt()
                        }
                    },
                    onValueChangeFinished = {
                        isUserSeeking = false
                        val mp = playerRef
                        if (mp != null && durationMs > 0) {
                            runCatching { mp.seekTo((seekFraction * durationMs).toInt()) }
                        }
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.30f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                )
            }
        }
    }
}

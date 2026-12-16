package app.altsquad.gemini.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SelectedMapPlace(
    val latitude: Double,
    val longitude: Double,
    val label: String
)

private data class MapSearchSuggestion(
    val latitude: Double,
    val longitude: Double,
    val title: String,
    val subtitle: String
)

private const val DEFAULT_LAT = 55.7558
private const val DEFAULT_LON = 37.6173
private const val DEFAULT_ZOOM = 11.0
private const val MAP_USER_AGENT = "NimbusAndroid/1.5.4"
private const val MAP_CACHE_SIZE_BYTES = 64L * 1024L * 1024L

private val mapLibreInitLock = Any()

@Volatile
private var sharedMapHttpClient: OkHttpClient? = null

private fun ensureMapLibreInitialized(context: Context): OkHttpClient {
    sharedMapHttpClient?.let { return it }
    return synchronized(mapLibreInitLock) {
        sharedMapHttpClient ?: run {
            val appContext = context.applicationContext
            val cacheDir = File(appContext.cacheDir, "maplibre_http_cache")
            val client = OkHttpClient.Builder()
                .cache(Cache(cacheDir, MAP_CACHE_SIZE_BYTES))
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .header("User-Agent", MAP_USER_AGENT)
                        .build()
                    chain.proceed(request)
                }
                .build()
            runCatching {
                MapLibre.getInstance(appContext)
                HttpRequestUtil.setOkHttpClient(client)
            }
            sharedMapHttpClient = client
            client
        }
    }
}

@Composable
fun MapPlacePickerDialog(
    onDismiss: () -> Unit,
    onConfirmPlace: (SelectedMapPlace) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()

    val httpClient = remember(context) { ensureMapLibreInitialized(context) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedLat by remember { mutableDoubleStateOf(DEFAULT_LAT) }
    var selectedLon by remember { mutableDoubleStateOf(DEFAULT_LON) }
    var selectedLabel by remember { mutableStateOf("Москва") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<MapSearchSuggestion>>(emptyList()) }

    var mapLibreRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var reverseGeocodeJob by remember { mutableStateOf<Job?>(null) }
    var triedFallbackStyle by remember(isDark) { mutableStateOf(false) }

    val primaryStyleUri = if (isDark) "asset://comaps_dark.json" else "asset://comaps_light.json"
    val fallbackStyleUri = if (isDark) {
        "https://tiles.openfreemap.org/styles/dark"
    } else {
        "https://tiles.openfreemap.org/styles/liberty"
    }

    var mapInitError by remember { mutableStateOf<String?>(null) }
    val mapView = remember {
        runCatching {
            val options = MapLibreMapOptions.createFromAttributes(context).textureMode(true)
            MapView(context, options).apply {
                onCreate(null)
            }
        }.onFailure { err ->
            mapInitError = err.message ?: err.javaClass.simpleName
        }.getOrNull()
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val mv = mapView ?: return@DisposableEffect onDispose {}
        var isDestroyed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> runCatching { mv.onStart() }
                Lifecycle.Event.ON_RESUME -> runCatching { mv.onResume() }
                Lifecycle.Event.ON_PAUSE -> runCatching { mv.onPause() }
                Lifecycle.Event.ON_STOP -> runCatching { mv.onStop() }
                Lifecycle.Event.ON_DESTROY -> {
                    if (!isDestroyed) {
                        isDestroyed = true
                        runCatching { mv.onDestroy() }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (!isDestroyed) {
                isDestroyed = true
                runCatching { mv.onPause() }
                runCatching { mv.onStop() }
                runCatching { mv.onDestroy() }
            }
        }
    }

    LaunchedEffect(isDark, mapLibreRef) {
        val map = mapLibreRef ?: return@LaunchedEffect
        triedFallbackStyle = false
        map.setStyle(Style.Builder().fromUri(primaryStyleUri))
    }

    fun scheduleReverseGeocode(lat: Double, lon: Double) {
        reverseGeocodeJob?.cancel()
        reverseGeocodeJob = scope.launch {
            delay(400)
            val resolved = withContext(Dispatchers.IO) {
                reverseGeocodePhoton(httpClient, lat, lon)
                    ?: reverseGeocodeNominatim(httpClient, lat, lon)
            }
            if (!resolved.isNullOrBlank()) {
                selectedLabel = resolved
            }
        }
    }

    fun flyToSuggestion(suggestion: MapSearchSuggestion) {
        selectedLat = suggestion.latitude
        selectedLon = suggestion.longitude
        selectedLabel = suggestion.title
        searchResults = emptyList()
        mapLibreRef?.animateCamera(
            CameraUpdateFactory.newLatLngZoom(
                LatLng(suggestion.latitude, suggestion.longitude),
                14.0
            ),
            600
        )
    }

    fun runSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        scope.launch {
            isSearching = true
            val results = withContext(Dispatchers.IO) {
                val photonResults = searchPhoton(httpClient, q, selectedLat, selectedLon)
                if (photonResults.isNotEmpty()) {
                    photonResults
                } else {
                    searchNominatim(httpClient, q)
                }
            }
            isSearching = false
            searchResults = results
            if (results.size == 1) {
                flyToSuggestion(results.first())
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            if (mapView == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Не удалось запустить карту MapLibre на этом устройстве: ${mapInitError ?: "неизвестная ошибка"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        mapView.apply {
                        addOnDidFailLoadingMapListener {
                            if (!triedFallbackStyle) {
                                triedFallbackStyle = true
                                mapLibreRef?.setStyle(Style.Builder().fromUri(fallbackStyleUri))
                            }
                        }
                        getMapAsync { map ->
                            mapLibreRef = map
                            map.uiSettings.apply {
                                isCompassEnabled = false
                                isLogoEnabled = false
                                isAttributionEnabled = false
                                isRotateGesturesEnabled = true
                                isTiltGesturesEnabled = true
                            }
                            map.cameraPosition = CameraPosition.Builder()
                                .target(LatLng(DEFAULT_LAT, DEFAULT_LON))
                                .zoom(DEFAULT_ZOOM)
                                .build()
                            map.setStyle(Style.Builder().fromUri(primaryStyleUri))

                            map.addOnMapClickListener { point ->
                                searchResults = emptyList()
                                selectedLat = point.latitude
                                selectedLon = point.longitude
                                map.animateCamera(
                                    CameraUpdateFactory.newLatLng(point),
                                    300
                                )
                                scheduleReverseGeocode(point.latitude, point.longitude)
                                true
                            }

                            map.addOnCameraIdleListener {
                                val target = map.cameraPosition.target ?: return@addOnCameraIdleListener
                                selectedLat = target.latitude
                                selectedLon = target.longitude
                                scheduleReverseGeocode(target.latitude, target.longitude)
                            }
                        }
                    }
                }
                )
            }

            // Center crosshair pin overlay
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                            shape = CircleShape
                        )
                )
            }

            // Top floating search bar and suggestions
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowBack,
                                contentDescription = "Закрыть карту",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        TextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                if (it.isBlank()) {
                                    searchResults = emptyList()
                                }
                            },
                            placeholder = {
                                Text(
                                    text = "Поиск места на карте...",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    searchResults = emptyList()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Очистить",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { runSearch() }, enabled = !isSearching) {
                            if (isSearching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Найти",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = searchResults.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                        shadowElevation = 6.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            searchResults.forEachIndexed { index, suggestion ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { flyToSuggestion(suggestion) }
                                        .padding(horizontal = 16.dp, vertical = 11.dp)
                                ) {
                                    Text(
                                        text = suggestion.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (suggestion.subtitle.isNotBlank()) {
                                        Text(
                                            text = suggestion.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (index < searchResults.lastIndex) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Right-side zoom & reset controls
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                shadowElevation = 5.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = {
                            mapLibreRef?.animateCamera(CameraUpdateFactory.zoomIn(), 250)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Увеличить масштаб",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.width(28.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                    IconButton(
                        onClick = {
                            mapLibreRef?.animateCamera(CameraUpdateFactory.zoomOut(), 250)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Уменьшить масштаб",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.width(28.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                    IconButton(
                        onClick = {
                            searchResults = emptyList()
                            selectedLat = DEFAULT_LAT
                            selectedLon = DEFAULT_LON
                            selectedLabel = "Москва"
                            mapLibreRef?.animateCamera(
                                CameraUpdateFactory.newLatLngZoom(
                                    LatLng(DEFAULT_LAT, DEFAULT_LON),
                                    DEFAULT_ZOOM
                                ),
                                500
                            )
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = "Сбросить на Москву",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Bottom floating area pill & "Выбрать место" button
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = "$selectedLabel (${String.format(Locale.US, "%.4f, %.4f", selectedLat, selectedLon)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                Button(
                    onClick = {
                        onConfirmPlace(
                            SelectedMapPlace(
                                latitude = selectedLat,
                                longitude = selectedLon,
                                label = selectedLabel
                            )
                        )
                    },
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Выбрать место",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

private fun searchPhoton(
    client: OkHttpClient,
    query: String,
    lat: Double,
    lon: Double
): List<MapSearchSuggestion> {
    return runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://photon.komoot.io/api/?q=$encoded&lang=ru&limit=5&lat=$lat&lon=$lon"
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching emptyList()
            val body = response.body?.string().orEmpty()
            val root = JSONObject(body)
            val features = root.optJSONArray("features") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until features.length()) {
                    val feature = features.optJSONObject(i) ?: continue
                    val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                    if (coords.length() < 2) continue
                    val resLon = coords.getDouble(0)
                    val resLat = coords.getDouble(1)
                    val props = feature.optJSONObject("properties") ?: JSONObject()
                    val title = formatPhotonTitle(props) ?: query
                    val subtitle = formatPhotonSubtitle(props, title)
                    add(
                        MapSearchSuggestion(
                            latitude = resLat,
                            longitude = resLon,
                            title = title,
                            subtitle = subtitle
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}

private fun searchNominatim(
    client: OkHttpClient,
    query: String
): List<MapSearchSuggestion> {
    return runCatching {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?format=json&limit=1&accept-language=ru&q=$encoded"
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching emptyList()
            val body = response.body?.string().orEmpty()
            val arr = JSONArray(body)
            if (arr.length() == 0) return@runCatching emptyList()
            val obj = arr.getJSONObject(0)
            val lat = obj.getString("lat").toDouble()
            val lon = obj.getString("lon").toDouble()
            val displayName = obj.optString("display_name", query)
            val parts = displayName.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val title = parts.take(2).joinToString(", ").ifBlank { query }
            val subtitle = parts.drop(2).take(2).joinToString(", ")
            listOf(
                MapSearchSuggestion(
                    latitude = lat,
                    longitude = lon,
                    title = title,
                    subtitle = subtitle
                )
            )
        }
    }.getOrDefault(emptyList())
}

private fun reverseGeocodePhoton(
    client: OkHttpClient,
    lat: Double,
    lon: Double
): String? {
    return runCatching {
        val url = "https://photon.komoot.io/reverse?lon=$lon&lat=$lat&lang=ru"
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null
            val body = response.body?.string().orEmpty()
            val root = JSONObject(body)
            val features = root.optJSONArray("features") ?: return@runCatching null
            if (features.length() == 0) return@runCatching null
            val props = features.optJSONObject(0)?.optJSONObject("properties") ?: return@runCatching null
            formatPhotonTitle(props)
        }
    }.getOrNull()
}

private fun reverseGeocodeNominatim(
    client: OkHttpClient,
    lat: Double,
    lon: Double
): String? {
    return runCatching {
        val url = "https://nominatim.openstreetmap.org/reverse?format=json&accept-language=ru&zoom=14&lat=$lat&lon=$lon"
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null
            val body = response.body?.string().orEmpty()
            val obj = JSONObject(body)
            val displayName = obj.optString("display_name", "")
            if (displayName.isBlank()) return@runCatching null
            displayName.split(",").take(2).joinToString(", ").trim().ifBlank { null }
        }
    }.getOrNull()
}

private fun formatPhotonTitle(props: JSONObject): String? {
    val name = props.optString("name").takeIf { it.isNotBlank() }
    val street = props.optString("street").takeIf { it.isNotBlank() }
    val house = props.optString("housenumber").takeIf { it.isNotBlank() }
    val streetLine = when {
        street != null && house != null -> "$street, $house"
        street != null -> street
        else -> null
    }
    val locality = props.optString("city").takeIf { it.isNotBlank() }
        ?: props.optString("town").takeIf { it.isNotBlank() }
        ?: props.optString("village").takeIf { it.isNotBlank() }
        ?: props.optString("state").takeIf { it.isNotBlank() }
    val parts = listOfNotNull(name, streetLine, locality).distinct().take(2)
    return parts.joinToString(", ").ifBlank { null }
}

private fun formatPhotonSubtitle(props: JSONObject, title: String): String {
    val parts = listOfNotNull(
        props.optString("city").takeIf { it.isNotBlank() },
        props.optString("state").takeIf { it.isNotBlank() },
        props.optString("country").takeIf { it.isNotBlank() }
    ).distinct().filterNot { title.contains(it, ignoreCase = true) }
    return parts.take(2).joinToString(", ")
}

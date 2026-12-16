package app.altsquad.gemini.ui.components

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class SelectedMapPlace(
    val latitude: Double,
    val longitude: Double,
    val label: String
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MapPlacePickerDialog(
    onDismiss: () -> Unit,
    onConfirmPlace: (SelectedMapPlace) -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedLat by remember { mutableDoubleStateOf(55.7558) }
    var selectedLon by remember { mutableDoubleStateOf(37.6173) }
    var selectedLabel by remember { mutableStateOf("Москва") }
    var isSearching by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun runSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        scope.launch {
            isSearching = true
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    val encoded = URLEncoder.encode(q, "UTF-8")
                    val conn = URL("https://nominatim.openstreetmap.org/search?format=json&limit=1&accept-language=ru&q=$encoded")
                        .openConnection() as HttpURLConnection
                    conn.setRequestProperty("User-Agent", "NimbusAndroid/1.5")
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    val text = conn.inputStream.bufferedReader().readText()
                    val arr = JSONArray(text)
                    if (arr.length() > 0) {
                        val obj = arr.getJSONObject(0)
                        Triple(
                            obj.getString("lat").toDouble(),
                            obj.getString("lon").toDouble(),
                            obj.optString("display_name", q)
                        )
                    } else {
                        null
                    }
                }.getOrNull()
            }
            isSearching = false
            if (found != null) {
                selectedLat = found.first
                selectedLon = found.second
                selectedLabel = found.third.split(",").take(2).joinToString(", ").trim().ifBlank { q }
                webViewRef?.evaluateJavascript(
                    "if(window.flyToCoords){window.flyToCoords(${found.first}, ${found.second}, 14);}",
                    null
                )
            }
        }
    }

    val htmlContent = remember(isDark) {
        val tileUrl = if (isDark) {
            "https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png"
        } else {
            "https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png"
        }
        val bgHex = if (isDark) "#111318" else "#eef1f4"
        """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
          <style>
            html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; background: $bgHex; }
            .leaflet-control-attribution { font-size: 9px !important; opacity: 0.55; }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <script>
            var map = L.map('map', { zoomControl: false }).setView([55.7558, 37.6173], 11);
            L.tileLayer('$tileUrl', {
              maxZoom: 19,
              subdomains: 'abcd',
              attribution: '&copy; OpenStreetMap &copy; CARTO'
            }).addTo(map);

            var revTimer = null;
            function notifyCenter() {
              var c = map.getCenter();
              if (window.NimbusMapBridge) {
                window.NimbusMapBridge.onCenterChanged(c.lat, c.lng);
              }
              if (revTimer) clearTimeout(revTimer);
              revTimer = setTimeout(function() {
                fetch('https://nominatim.openstreetmap.org/reverse?format=json&accept-language=ru&zoom=14&lat=' + c.lat + '&lon=' + c.lng)
                  .then(function(r) { return r.json(); })
                  .then(function(data) {
                    if (data && data.display_name && window.NimbusMapBridge) {
                      var parts = data.display_name.split(',').slice(0, 2).join(', ').trim();
                      window.NimbusMapBridge.onAddressResolved(parts || data.display_name);
                    }
                  }).catch(function(){});
              }, 450);
            }
            map.on('moveend', notifyCenter);
            window.flyToCoords = function(lat, lon, zoom) {
              map.flyTo([lat, lon], zoom || 14, { duration: 0.7 });
            };
          </script>
        </body>
        </html>
        """.trimIndent()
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
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onCenterChanged(lat: Double, lon: Double) {
                                    post {
                                        selectedLat = lat
                                        selectedLon = lon
                                    }
                                }

                                @JavascriptInterface
                                fun onAddressResolved(name: String) {
                                    post {
                                        if (name.isNotBlank()) {
                                            selectedLabel = name.trim()
                                        }
                                    }
                                }
                            },
                            "NimbusMapBridge"
                        )
                        loadDataWithBaseURL("https://nimbus.local/", htmlContent, "text/html", "UTF-8", null)
                        webViewRef = this
                    }
                }
            )

            // Fixed center pin indicator
            Box(
                modifier = Modifier.align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp,
                    modifier = Modifier.size(36.dp)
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
            }

            // Top floating search bar
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .fillMaxWidth()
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
                        onValueChange = { searchQuery = it },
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
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Очистить",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { runSearch() }, enabled = !isSearching) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Найти",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Bottom floating area pill & "Узнать больше об этой области" button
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
                        text = "Узнать больше об этой области",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

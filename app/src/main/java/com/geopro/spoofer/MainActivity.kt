package com.geopro.spoofer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

private val BgDark = Color(0xFF0A0F1C)
private val CardDark = Color(0xFF131B2E)
private val AccentCyan = Color(0xFF00E5FF)
private val AccentEmerald = Color(0xFF10B981)
private val AccentAmber = Color(0xFFF59E0B)
private val TextMuted = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scheme = darkColorScheme(
                primary = AccentCyan,
                secondary = AccentEmerald,
                background = BgDark,
                surface = CardDark
            )
            MaterialTheme(colorScheme = scheme) {
                MocPOGOFullApp(
                    onStartService = { cfg ->
                        val intent = Intent(this, MockLocationService::class.java).apply {
                            putExtra(MockLocationService.EXTRA_MODE, cfg.mode.name)
                            putExtra(MockLocationService.EXTRA_LAT, cfg.lat)
                            putExtra(MockLocationService.EXTRA_LNG, cfg.lng)
                            putExtra(MockLocationService.EXTRA_SPEED_KMH, cfg.speedKmh)
                            putExtra(MockLocationService.EXTRA_DRIFT, cfg.driftMeters)
                            putExtra(MockLocationService.EXTRA_INTERVAL, cfg.intervalMs)
                            putExtra(MockLocationService.EXTRA_REALISTIC, cfg.realisticSpeed)
                            putExtra(MockLocationService.EXTRA_LOOP, cfg.loopRoute)
                            putExtra(MockLocationService.EXTRA_PING_PONG, cfg.pingPong)
                            if (cfg.waypoints.size >= 2) {
                                val arr = DoubleArray(cfg.waypoints.size * 2)
                                cfg.waypoints.forEachIndexed { i, p ->
                                    arr[i * 2] = p.lat
                                    arr[i * 2 + 1] = p.lng
                                }
                                putExtra(MockLocationService.EXTRA_ROUTE_COORDS, arr)
                            }
                        }
                        startForegroundService(intent)
                    },
                    onStopService = {
                        val intent = Intent(this, MockLocationService::class.java).apply {
                            action = MockLocationService.ACTION_STOP
                        }
                        startService(intent)
                    },
                    onOpenDevOptions = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                    }
                )
            }
        }
    }
}

data class SpoofConfig(
    val mode: SpoofMode,
    val lat: Double,
    val lng: Double,
    val speedKmh: Double,
    val driftMeters: Double,
    val intervalMs: Long,
    val realisticSpeed: Boolean,
    val loopRoute: Boolean,
    val pingPong: Boolean,
    val waypoints: List<GeoPoint>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MocPOGOFullApp(
    onStartService: (SpoofConfig) -> Unit,
    onStopService: () -> Unit,
    onOpenDevOptions: () -> Unit
) {
    val context = LocalContext.current

    val presets = remember {
        listOf(
            GeoPoint("Praya Pusat", -8.7056, 116.2704),
            GeoPoint("Mandalika", -8.8955, 116.3064),
            GeoPoint("Kuta Lombok", -8.8958, 116.2776),
            GeoPoint("Bandara LOP", -8.7573, 116.2767)
        )
    }

    var selectedMode by remember { mutableStateOf(SpoofMode.TELEPORT) }
    var latText by remember { mutableStateOf("-8.7056") }
    var lngText by remember { mutableStateOf("116.2704") }
    var speedKmh by remember { mutableFloatStateOf(5.0f) }
    var driftMeters by remember { mutableFloatStateOf(3.0f) }
    var intervalMs by remember { mutableFloatStateOf(1000f) }
    var realisticSpeed by remember { mutableStateOf(true) }
    var loopRoute by remember { mutableStateOf(true) }
    var pingPong by remember { mutableStateOf(false) }
    var isActive by remember { mutableStateOf(false) }
    var cooldownSec by remember { mutableLongStateOf(0L) }
    var activeTab by remember { mutableIntStateOf(0) }

    var waypoints by remember {
        mutableStateOf(
            listOf(
                GeoPoint("Praya", -8.7056, 116.2704),
                GeoPoint("Kuta", -8.8958, 116.2776),
                GeoPoint("Mandalika", -8.8955, 116.3064)
            )
        )
    }

    LaunchedEffect(cooldownSec) {
        while (cooldownSec > 0) {
            delay(1000L)
            cooldownSec -= 1L
        }
    }

    fun currentLat(): Double = latText.toDoubleOrNull() ?: -8.7056
    fun currentLng(): Double = lngText.toDoubleOrNull() ?: 116.2704

    fun startSpoof() {
        val lat = currentLat()
        val lng = currentLng()
        val dist = GeoEngine.distanceMeters(-8.7056, 116.2704, lat, lng)
        if (selectedMode == SpoofMode.TELEPORT && dist > 15000.0) {
            cooldownSec = GeoEngine.recommendedCooldownSeconds(dist)
        }
        val routePts = when (selectedMode) {
            SpoofMode.TWO_SPOT -> waypoints.take(2)
            SpoofMode.MULTI_SPOT -> waypoints
            else -> emptyList()
        }
        onStartService(
            SpoofConfig(
                mode = selectedMode,
                lat = lat,
                lng = lng,
                speedKmh = speedKmh.toDouble(),
                driftMeters = driftMeters.toDouble(),
                intervalMs = intervalMs.toLong().coerceAtLeast(250L),
                realisticSpeed = realisticSpeed,
                loopRoute = loopRoute,
                pingPong = pingPong,
                waypoints = routePts
            )
        )
        isActive = true
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardDark),
                title = {
                    Column {
                        Text("GeoPro MocPOGO Full", fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            if (isActive) "LIVE • ${selectedMode.label}" else "STANDBY • Siap Spoof",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isActive) AccentEmerald else TextMuted
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onOpenDevOptions) {
                        Text("Opsi Dev", color = AccentCyan)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = CardDark) {
                NavigationBarItem(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    icon = { Text("RADAR", color = if (activeTab == 0) AccentCyan else TextMuted, fontWeight = FontWeight.Bold) },
                    label = { Text("Utama") }
                )
                NavigationBarItem(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    icon = { Text("RUTE", color = if (activeTab == 1) AccentCyan else TextMuted, fontWeight = FontWeight.Bold) },
                    label = { Text("Waypoint") }
                )
                NavigationBarItem(
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    icon = { Text("PRO", color = if (activeTab == 2) AccentCyan else TextMuted, fontWeight = FontWeight.Bold) },
                    label = { Text("Setelan") }
                )
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SpoofMode.values().forEach { mode ->
                        FilterChip(
                            selected = mode == selectedMode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.label, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (cooldownSec > 0) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF2B1D06)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Cooldown Aman: ${cooldownSec / 60}m ${cooldownSec % 60}s",
                            color = AccentAmber,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            when (activeTab) {
                0 -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(175.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Brush.verticalGradient(listOf(Color(0xFF0E1A2B), Color(0xFF080D16))))
                                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val c = Offset(size.width / 2f, size.height / 2f)
                                        val maxR = minOf(size.width, size.height) * 0.44f
                                        for (k in 1..3) {
                                            drawCircle(
                                                color = AccentCyan.copy(alpha = 0.22f),
                                                radius = maxR * (k / 3f),
                                                center = c,
                                                style = Stroke(width = 1.5f)
                                            )
                                        }
                                        drawLine(AccentCyan.copy(alpha = 0.25f), Offset(0f, c.y), Offset(size.width, c.y))
                                        drawLine(AccentCyan.copy(alpha = 0.25f), Offset(c.x, 0f), Offset(c.x, size.height))
                                        drawCircle(color = if (isActive) AccentEmerald else AccentCyan, radius = 11f, center = c)
                                    }
                                    Text(
                                        "LOMBOK RADAR • $latText, $lngText",
                                        color = AccentCyan,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = latText,
                                        onValueChange = { latText = it },
                                        label = { Text("Latitude") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = lngText,
                                        onValueChange = { lngText = it },
                                        label = { Text("Longitude") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    presets.take(2).forEach { p ->
                                        AssistChip(
                                            onClick = {
                                                latText = p.lat.toString()
                                                lngText = p.lng.toString()
                                            },
                                            label = { Text(p.name, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Nudge Arah Cepat • ${speedKmh.toInt()} km/jam", fontWeight = FontWeight.SemiBold, color = Color.White)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    listOf("U" to 0.0, "S" to 180.0, "B" to 270.0, "T" to 90.0).forEach { (label, bearing) ->
                                        OutlinedButton(
                                            onClick = {
                                                val stepM = (speedKmh / 3.6) * (intervalMs / 1000.0) * 3.0
                                                val moved = GeoEngine.moveByMeters(currentLat(), currentLng(), stepM, bearing)
                                                latText = String.format(Locale.US, "%.6f", moved.first)
                                                lngText = String.format(Locale.US, "%.6f", moved.second)
                                            },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
                                        ) {
                                            Text(label, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Waypoints (${waypoints.size})", fontWeight = FontWeight.Bold, color = Color.White)
                                    Button(onClick = {
                                        waypoints = waypoints + GeoPoint(
                                            "Titik ${waypoints.size + 1}",
                                            currentLat(),
                                            currentLng()
                                        )
                                    }) {
                                        Text("+ Tambah")
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = loopRoute, onClick = { loopRoute = !loopRoute }, label = { Text("Loop") })
                                    FilterChip(selected = pingPong, onClick = { pingPong = !pingPong }, label = { Text("Ping-Pong") })
                                }
                            }
                        }
                    }
                    itemsIndexed(waypoints) { idx, wp ->
                        Card(colors = CardDefaults.cardColors(containerColor = CardDark)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("${idx + 1}. ${wp.name}", fontWeight = FontWeight.SemiBold, color = Color.White)
                                    Text("${wp.lat}, ${wp.lng}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                                TextButton(onClick = {
                                    if (waypoints.size > 2) waypoints = waypoints.filterIndexed { i, _ -> i != idx }
                                }) {
                                    Text("Hapus", color = Color(0xFFF87171))
                                }
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = {
                                val gpx = GeoEngine.exportGpx(waypoints)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("route.gpx", gpx))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Salin GPX Rute ke Clipboard")
                        }
                    }
                }

                2 -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = CardDark),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Kecepatan Target: ${speedKmh.toInt()} km/jam", color = Color.White)
                                Slider(value = speedKmh, onValueChange = { speedKmh = it }, valueRange = 1f..100f)

                                Text("GPS Drift: ${String.format(Locale.US, "%.1f", driftMeters)} m", color = Color.White)
                                Slider(value = driftMeters, onValueChange = { driftMeters = it }, valueRange = 0f..20f)

                                Text("Interval Update: ${intervalMs.toInt()} ms", color = Color.White)
                                Slider(value = intervalMs, onValueChange = { intervalMs = it }, valueRange = 250f..4000f)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Fluktuasi Kecepatan Realistis (±25%)", color = Color.White)
                                    Switch(checked = realisticSpeed, onCheckedChange = { realisticSpeed = it })
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { startSpoof() },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentEmerald),
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Text(if (isActive) "Perbarui Spoof" else "Mulai Spoof", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            onStopService()
                            isActive = false
                        },
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Text("Hentikan", color = Color.White)
                    }
                }
            }
        }
    }
}

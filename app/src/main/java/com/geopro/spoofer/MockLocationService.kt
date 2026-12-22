package com.geopro.spoofer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import java.util.Locale
import kotlin.math.cos
import kotlin.random.Random

class MockLocationService : Service() {

    private lateinit var locationManager: LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false

    private var mode = SpoofMode.TELEPORT
    private var baseLat = -8.7056
    private var baseLng = 116.2704
    private var altitude = 115.0
    private var speedKmh = 5.0
    private var driftMeters = 3.0
    private var intervalMs = 1000L
    private var realisticSpeed = true
    private var loopRoute = true
    private var pingPong = false

    private var waypoints: List<GeoPoint> = emptyList()
    private var currentSegment = 0
    private var direction = 1
    private var currentBearing = 0f

    private val mockRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            stepAndInject()
            handler.postDelayed(this, intervalMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMocking()
            stopSelf()
            return START_NOT_STICKY
        }

        val modeName = intent?.getStringExtra(EXTRA_MODE) ?: SpoofMode.TELEPORT.name
        mode = runCatching { SpoofMode.valueOf(modeName) }.getOrDefault(SpoofMode.TELEPORT)

        baseLat = intent?.getDoubleExtra(EXTRA_LAT, baseLat) ?: baseLat
        baseLng = intent?.getDoubleExtra(EXTRA_LNG, baseLng) ?: baseLng
        speedKmh = intent?.getDoubleExtra(EXTRA_SPEED_KMH, speedKmh) ?: speedKmh
        driftMeters = intent?.getDoubleExtra(EXTRA_DRIFT, driftMeters) ?: driftMeters
        intervalMs = intent?.getLongExtra(EXTRA_INTERVAL, intervalMs) ?: intervalMs
        realisticSpeed = intent?.getBooleanExtra(EXTRA_REALISTIC, true) ?: true
        loopRoute = intent?.getBooleanExtra(EXTRA_LOOP, true) ?: true
        pingPong = intent?.getBooleanExtra(EXTRA_PING_PONG, false) ?: false

        val coords = intent?.getDoubleArrayExtra(EXTRA_ROUTE_COORDS)
        if (coords != null && coords.size >= 4) {
            val pts = mutableListOf<GeoPoint>()
            var i = 0
            while (i + 1 < coords.size) {
                pts.add(GeoPoint("WP-" + (pts.size + 1), coords[i], coords[i + 1], altitude))
                i += 2
            }
            waypoints = pts
            currentSegment = 0
            direction = 1
            baseLat = pts.first().lat
            baseLng = pts.first().lng
        } else {
            waypoints = emptyList()
        }

        val latStr = String.format(Locale.US, "%.4f", baseLat)
        val lngStr = String.format(Locale.US, "%.4f", baseLng)
        startForeground(NOTIF_ID, buildNotification("${mode.label} aktif • $latStr, $lngStr"))
        startMocking()
        return START_STICKY
    }

    private fun startMocking() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                locationManager.addTestProvider(
                    LocationManager.GPS_PROVIDER,
                    false, false, false, false, true, true, true,
                    ProviderProperties.POWER_USAGE_LOW,
                    ProviderProperties.ACCURACY_FINE
                )
            } else {
                @Suppress("DEPRECATION")
                locationManager.addTestProvider(
                    LocationManager.GPS_PROVIDER,
                    false, false, false, false, true, true, true, 1, 1
                )
            }
            locationManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
            isRunning = true
            handler.removeCallbacks(mockRunnable)
            handler.post(mockRunnable)
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: IllegalArgumentException) {
            isRunning = true
            handler.removeCallbacks(mockRunnable)
            handler.post(mockRunnable)
        }
    }

    private fun stepAndInject() {
        val dtSec = intervalMs / 1000.0
        val factor = if (realisticSpeed) Random.nextDouble(0.75, 1.25) else 1.0
        val effectiveSpeedMs = (speedKmh * factor) / 3.6

        when (mode) {
            SpoofMode.TELEPORT -> {
                currentBearing = Random.nextFloat() * 360f
            }
            SpoofMode.JOYSTICK -> {
                if (speedKmh > 0.2) {
                    val stepM = effectiveSpeedMs * dtSec
                    val moved = GeoEngine.moveByMeters(baseLat, baseLng, stepM, currentBearing.toDouble())
                    baseLat = moved.first
                    baseLng = moved.second
                }
            }
            SpoofMode.TWO_SPOT, SpoofMode.MULTI_SPOT -> {
                if (waypoints.size >= 2) {
                    val nextIdx = (currentSegment + direction).coerceIn(0, waypoints.lastIndex)
                    val target = waypoints[nextIdx]
                    val dist = GeoEngine.distanceMeters(baseLat, baseLng, target.lat, target.lng)
                    val stepM = effectiveSpeedMs * dtSec
                    currentBearing = GeoEngine.bearingDegrees(baseLat, baseLng, target.lat, target.lng)

                    if (dist <= stepM || dist < 4.0) {
                        baseLat = target.lat
                        baseLng = target.lng
                        if (direction > 0 && nextIdx == waypoints.lastIndex) {
                            if (pingPong) {
                                direction = -1
                            } else if (loopRoute) {
                                currentSegment = 0
                                baseLat = waypoints.first().lat
                                baseLng = waypoints.first().lng
                            } else {
                                isRunning = false
                            }
                        } else if (direction < 0 && nextIdx == 0) {
                            if (pingPong) {
                                direction = 1
                            } else if (loopRoute) {
                                currentSegment = 0
                            } else {
                                isRunning = false
                            }
                        } else {
                            currentSegment = nextIdx
                        }
                    } else {
                        val moved = GeoEngine.moveByMeters(baseLat, baseLng, stepM, currentBearing.toDouble())
                        baseLat = moved.first
                        baseLng = moved.second
                    }
                }
            }
        }

        val driftLat = (Random.nextDouble(-driftMeters, driftMeters)) / 111320.0
        val driftLng = (Random.nextDouble(-driftMeters, driftMeters)) /
            (111320.0 * cos(Math.toRadians(baseLat)))

        val mockLocation = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = baseLat + driftLat
            longitude = baseLng + driftLng
            altitude = this@MockLocationService.altitude + Random.nextDouble(-0.6, 0.6)
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            accuracy = 2.2f + Random.nextFloat() * 1.8f
            speed = if (mode == SpoofMode.TELEPORT) 0f else effectiveSpeedMs.toFloat()
            bearing = currentBearing
        }

        try {
            locationManager.setTestProviderLocation(LocationManager.GPS_PROVIDER, mockLocation)
        } catch (_: Exception) { }
    }

    private fun stopMocking() {
        isRunning = false
        handler.removeCallbacks(mockRunnable)
        try {
            locationManager.removeTestProvider(LocationManager.GPS_PROVIDER)
        } catch (_: Exception) { }
    }

    override fun onDestroy() {
        stopMocking()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "GeoPro MocPOGO Engine",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("GeoPro MocPOGO Full")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "geopro_mocpogo_channel"
        const val NOTIF_ID = 2026
        const val ACTION_STOP = "com.geopro.spoofer.STOP"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_LAT = "extra_lat"
        const val EXTRA_LNG = "extra_lng"
        const val EXTRA_SPEED_KMH = "extra_speed_kmh"
        const val EXTRA_DRIFT = "extra_drift"
        const val EXTRA_INTERVAL = "extra_interval"
        const val EXTRA_REALISTIC = "extra_realistic"
        const val EXTRA_LOOP = "extra_loop"
        const val EXTRA_PING_PONG = "extra_ping_pong"
        const val EXTRA_ROUTE_COORDS = "extra_route_coords"
    }
}

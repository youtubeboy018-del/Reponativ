package com.example.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.webkit.JavascriptInterface
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R

object NativeHardwareBridge {

    private const val CHANNEL_ID = "hopenative_runtime_channel"

    fun hasPermission(context: Context, manifestPermission: String): Boolean {
        return if (manifestPermission == Manifest.permission.POST_NOTIFICATIONS && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            true
        } else {
            ContextCompat.checkSelfPermission(context, manifestPermission) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun vibrate(context: Context, durationMs: Long = 100L): Boolean {
        return runCatching {
            val clamped = durationMs.coerceIn(20L, 1000L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(clamped, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createOneShot(clamped, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(clamped)
                }
            }
            true
        }.getOrDefault(false)
    }

    fun sendNotification(
        context: Context,
        title: String,
        message: String,
        largeIcon: android.graphics.Bitmap? = null,
        subText: String? = null
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        ) {
            return false
        }
        return runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Faysal Native App Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(channel)
            }
            val cleanMsg = message.ifBlank { "Native notification triggered" }
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title.ifBlank { "Faysal Native" })
                .setContentText(cleanMsg)
                .setStyle(NotificationCompat.BigTextStyle().bigText(cleanMsg))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
            if (largeIcon != null) {
                builder.setLargeIcon(largeIcon)
            }
            if (!subText.isNullOrBlank()) {
                builder.setSubText(subText)
            }
            nm.notify((System.currentTimeMillis() % 10000).toInt(), builder.build())
            true
        }.getOrDefault(false)
    }

    fun getNetworkStatus(context: Context): String {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return "Offline"
            val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data Connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet Connected"
                else -> "Connected"
            }
        }.getOrDefault("Unknown")
    }

    @SuppressLint("MissingPermission")
    fun getCoarseLocationSummary(context: Context): String {
        if (!hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)) {
            return "Location permission not granted"
        }
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            if (loc != null) {
                "Lat %.4f, Lon %.4f".format(loc.latitude, loc.longitude)
            } else {
                "GPS Ready (waiting for fix)"
            }
        }.getOrDefault("Location unavailable")
    }

    fun getDeviceSummary(context: Context): String {
        val net = getNetworkStatus(context)
        return "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} • $net"
    }
}

class HopeNativeJsBridge(
    private val context: Context,
    private val enabledPermissions: Set<String>,
    private val onFeedback: (String) -> Unit,
    private val dbConnectedProvider: () -> Boolean = { true },
    private val onRequestDbConnect: () -> Unit = {}
) {
    @JavascriptInterface
    fun vibrate(ms: Long) {
        if ("VIBRATE" !in enabledPermissions) {
            onFeedback("Blocked: VIBRATE permission is disabled in project settings")
            return
        }
        NativeHardwareBridge.vibrate(context, ms)
        onFeedback("Vibrated (${ms}ms)")
    }

    @JavascriptInterface
    fun notify(title: String, body: String) {
        if ("POST_NOTIFICATIONS" !in enabledPermissions) {
            onFeedback("Blocked: POST_NOTIFICATIONS permission is disabled")
            return
        }
        val sent = NativeHardwareBridge.sendNotification(context, title, body)
        onFeedback(if (sent) "Notification sent: $title" else "Grant notification permission first")
    }

    @JavascriptInterface
    fun toast(message: String) {
        onFeedback(message)
    }

    @JavascriptInterface
    fun getDeviceInfo(): String {
        return NativeHardwareBridge.getDeviceSummary(context)
    }

    @JavascriptInterface
    fun getLocation(): String {
        return if ("ACCESS_COARSE_LOCATION" in enabledPermissions || "ACCESS_FINE_LOCATION" in enabledPermissions) {
            NativeHardwareBridge.getCoarseLocationSummary(context)
        } else {
            "Location permission disabled in project"
        }
    }

    @JavascriptInterface
    fun isDatabaseConnected(): Boolean = dbConnectedProvider()

    @JavascriptInterface
    fun connectDatabase(): Boolean {
        onRequestDbConnect()
        return true
    }

    @JavascriptInterface
    fun readRecentSms(@Suppress("UNUSED_PARAMETER") limit: Int): String {
        return if ("READ_SMS" in enabledPermissions) {
            "[]"
        } else {
            onFeedback("Enable READ_SMS in Permissions tab for exported APK")
            "[]"
        }
    }
}

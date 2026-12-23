package com.example.utils

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.util.Locale
import java.util.TimeZone

data class DeviceTelemetry(
    val deviceId: String,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val hardware: String,
    val board: String,
    val androidVersion: String,
    val sdkInt: Int,
    val securityPatch: String,
    val appVersionName: String,
    val appVersionCode: Long,
    val locale: String,
    val timezone: String,
    val networkType: String,
    val localIp: String,
    val publicIp: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationLabel: String = "",
    val locationSource: String = "UNAVAILABLE",
    val capturedAtMillis: Long
) {
    fun toFirestoreMap(ownerUid: String?): HashMap<String, Any> = hashMapOf<String, Any>(
        "deviceId" to deviceId,
        "ownerUid" to (ownerUid ?: ""),
        "manufacturer" to manufacturer,
        "brand" to brand,
        "model" to model,
        "device" to device,
        "hardware" to hardware,
        "board" to board,
        "androidVersion" to androidVersion,
        "sdkInt" to sdkInt,
        "securityPatch" to securityPatch,
        "appVersionName" to appVersionName,
        "appVersionCode" to appVersionCode,
        "locale" to locale,
        "timezone" to timezone,
        "networkType" to networkType,
        "localIp" to localIp,
        "publicIp" to publicIp,
        "locationLabel" to locationLabel,
        "locationSource" to locationSource,
        "capturedAtMillis" to capturedAtMillis
    ).apply {
        if (latitude != null && longitude != null) {
            put("latitude", latitude)
            put("longitude", longitude)
        }
    }

    fun summaryLine(): String {
        val ipText = publicIp.ifBlank { localIp.ifBlank { "Offline" } }
        val locPart = if (locationLabel.isNotBlank()) " • Loc: $locationLabel" else ""
        return "$manufacturer $model • Android $androidVersion (SDK $sdkInt) • IP: $ipText$locPart"
    }
}

private data class CollectedLocation(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val label: String = "",
    val source: String = "UNAVAILABLE"
)

private data class IpGeoInfo(
    val publicIp: String = "",
    val label: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
)

/**
 * Collects standard, Play-compliant phone system info, IP addresses, and coarse/IP device location.
 */
object DeviceTelemetryCollector {
    private const val LOCATION_PREFS = "medicare_device_location_cache"

    fun hasCoarseLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun cachedLocationLabel(context: Context): String =
        context.getSharedPreferences(LOCATION_PREFS, Context.MODE_PRIVATE)
            .getString("last_location_label", "")
            .orEmpty()

    @SuppressLint("HardwareIds")
    fun collectLocalSnapshot(context: Context): DeviceTelemetry {
        val deviceId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().ifBlank { "device-${Build.MODEL.replace(" ", "_")}" }

        val pkgInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionName = pkgInfo?.versionName.orEmpty().ifBlank { "1.0" }
        val versionCode = if (pkgInfo == null) 1L else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode
            else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
        }

        val prefs = context.getSharedPreferences(LOCATION_PREFS, Context.MODE_PRIVATE)
        val cachedLabel = prefs.getString("last_location_label", "").orEmpty()
        val cachedSource = prefs.getString("last_location_source", "UNAVAILABLE").orEmpty()
        val hasCoords = prefs.contains("last_lat") && prefs.contains("last_lng")
        val cachedLat = if (hasCoords) prefs.getFloat("last_lat", 0f).toDouble() else null
        val cachedLng = if (hasCoords) prefs.getFloat("last_lng", 0f).toDouble() else null

        val coarseLoc = readCoarseLocationBestEffort(context)
        val resolvedLoc = when {
            coarseLoc != null -> coarseLoc
            cachedLabel.isNotBlank() -> CollectedLocation(
                latitude = cachedLat,
                longitude = cachedLng,
                label = cachedLabel,
                source = cachedSource.ifBlank { "CACHED" }
            )
            else -> CollectedLocation()
        }

        return DeviceTelemetry(
            deviceId = deviceId,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            board = Build.BOARD.orEmpty(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH.orEmpty() else "",
            appVersionName = versionName,
            appVersionCode = versionCode,
            locale = Locale.getDefault().toLanguageTag(),
            timezone = TimeZone.getDefault().id,
            networkType = detectNetworkType(context),
            localIp = readLocalIpv4(),
            publicIp = "",
            latitude = resolvedLoc.latitude,
            longitude = resolvedLoc.longitude,
            locationLabel = resolvedLoc.label,
            locationSource = resolvedLoc.source,
            capturedAtMillis = System.currentTimeMillis()
        )
    }

    suspend fun collectWithPublicIp(context: Context): DeviceTelemetry = withContext(Dispatchers.IO) {
        val base = collectLocalSnapshot(context)
        val coarseLoc = readCoarseLocationBestEffort(context)
        val ipGeo = if (base.networkType != "OFFLINE") fetchIpAndGeoBestEffort() else IpGeoInfo()
        val publicIp = ipGeo.publicIp.ifBlank {
            if (base.networkType != "OFFLINE") fetchPublicIpBestEffort() else ""
        }

        val finalLoc = when {
            coarseLoc != null -> {
                val labelWithGeocode = if (coarseLoc.label.startsWith("Lat ") || coarseLoc.label.isBlank()) {
                    reverseGeocodeLabel(context, coarseLoc.latitude, coarseLoc.longitude)
                        .ifBlank { ipGeo.label }
                        .ifBlank { coarseLoc.label }
                } else coarseLoc.label
                coarseLoc.copy(label = labelWithGeocode)
            }
            ipGeo.label.isNotBlank() || (ipGeo.latitude != null && ipGeo.longitude != null) -> CollectedLocation(
                latitude = ipGeo.latitude,
                longitude = ipGeo.longitude,
                label = ipGeo.label.ifBlank {
                    if (ipGeo.latitude != null && ipGeo.longitude != null) {
                        String.format(Locale.US, "Lat %.4f, Lng %.4f", ipGeo.latitude, ipGeo.longitude)
                    } else ""
                },
                source = "IP_GEOLOCATION"
            )
            base.locationLabel.isNotBlank() -> CollectedLocation(
                latitude = base.latitude,
                longitude = base.longitude,
                label = base.locationLabel,
                source = base.locationSource
            )
            else -> CollectedLocation()
        }

        if (finalLoc.label.isNotBlank()) {
            context.getSharedPreferences(LOCATION_PREFS, Context.MODE_PRIVATE).edit()
                .putString("last_location_label", finalLoc.label)
                .putString("last_location_source", finalLoc.source)
                .apply {
                    if (finalLoc.latitude != null && finalLoc.longitude != null) {
                        putFloat("last_lat", finalLoc.latitude.toFloat())
                        putFloat("last_lng", finalLoc.longitude.toFloat())
                    }
                }
                .apply()
        }

        base.copy(
            publicIp = publicIp,
            latitude = finalLoc.latitude,
            longitude = finalLoc.longitude,
            locationLabel = finalLoc.label,
            locationSource = finalLoc.source,
            capturedAtMillis = System.currentTimeMillis()
        )
    }

    @SuppressLint("MissingPermission")
    private fun readCoarseLocationBestEffort(context: Context): CollectedLocation? {
        if (!hasCoarseLocationPermission(context)) return null
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@runCatching null
            val candidates = listOf(
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
                LocationManager.GPS_PROVIDER
            )
            var best: Location? = null
            for (provider in candidates) {
                val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
                if (best == null || loc.time > best.time) {
                    best = loc
                }
            }
            if (best == null) return@runCatching null
            val coordLabel = String.format(Locale.US, "Lat %.4f, Lng %.4f", best.latitude, best.longitude)
            val resolvedLabel = reverseGeocodeLabel(context, best.latitude, best.longitude).ifBlank { coordLabel }
            CollectedLocation(
                latitude = best.latitude,
                longitude = best.longitude,
                label = resolvedLabel,
                source = "COARSE_LOCATION"
            )
        }.getOrNull()
    }

    private fun reverseGeocodeLabel(context: Context, lat: Double?, lng: Double?): String {
        if (lat == null || lng == null) return ""
        return runCatching {
            if (!Geocoder.isPresent()) return@runCatching ""
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocation(lat, lng, 1).orEmpty()
            val addr = results.firstOrNull() ?: return@runCatching ""
            listOfNotNull(
                addr.locality?.takeIf { it.isNotBlank() } ?: addr.subAdminArea?.takeIf { it.isNotBlank() },
                addr.adminArea?.takeIf { it.isNotBlank() },
                addr.countryName?.takeIf { it.isNotBlank() }
            ).distinct().joinToString(", ")
        }.getOrDefault("")
    }

    private fun detectNetworkType(context: Context): String = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching "UNKNOWN"
        val net = cm.activeNetwork ?: return@runCatching "OFFLINE"
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching "OFFLINE"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            else -> "OTHER"
        }
    }.getOrDefault("UNKNOWN")

    private fun readLocalIpv4(): String = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching ""
        while (interfaces.hasMoreElements()) {
            val intf = interfaces.nextElement()
            if (!intf.isUp || intf.isLoopback) continue
            val addrs = intf.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (!addr.isLoopbackAddress && addr is Inet4Address) {
                    val host = addr.hostAddress.orEmpty()
                    if (host.isNotBlank()) return@runCatching host
                }
            }
        }
        ""
    }.getOrDefault("")

    private fun fetchIpAndGeoBestEffort(): IpGeoInfo = runCatching {
        val conn = (URL("https://ipwho.is/").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4000
            readTimeout = 4000
            useCaches = false
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatching IpGeoInfo()
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            if (!json.optBoolean("success", true)) return@runCatching IpGeoInfo()
            val ip = json.optString("ip", "").trim().take(64)
            val city = json.optString("city", "").trim()
            val region = json.optString("region", "").trim()
            val country = json.optString("country", "").trim()
            val label = listOf(city, region, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
            val lat = if (json.has("latitude") && !json.isNull("latitude")) json.optDouble("latitude") else null
            val lng = if (json.has("longitude") && !json.isNull("longitude")) json.optDouble("longitude") else null
            IpGeoInfo(
                publicIp = ip,
                label = label,
                latitude = lat?.takeIf { !it.isNaN() },
                longitude = lng?.takeIf { !it.isNaN() }
            )
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(IpGeoInfo())

    private fun fetchPublicIpBestEffort(): String = runCatching {
        val conn = (URL("https://api.ipify.org?format=text").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4000
            readTimeout = 4000
            useCaches = false
        }
        try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText().trim().take(64) }
            } else ""
        } finally {
            conn.disconnect()
        }
    }.getOrDefault("")
}

package com.aquafloat.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class SourceMode(val key: String, val label: String, val detail: String) {
    Local("local", "LAN", "Cùng WiFi / RJ45 với trạm B"),
    Cloud("cloud", "Google Sheet", "Xem từ xa qua Apps Script")
}

object Api {
    suspend fun get(url: String, timeoutMs: Int = 8000): JSONObject = withContext(Dispatchers.IO) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            requestMethod = "GET"
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }
}

/** Vòng quét dữ liệu, giữ cấu hình trong SharedPreferences. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("aqua", Context.MODE_PRIVATE)

    var snap: Snapshot? by mutableStateOf(null)
        private set
    var history: List<HistorySample> by mutableStateOf(emptyList())
        private set
    var statusText: String by mutableStateOf("Đang kết nối…")
        private set
    var statusColor: Color by mutableStateOf(Theme.muted)
        private set
    var lastUpdate: Long? by mutableStateOf(null)
        private set
    var usedEndpoint: String by mutableStateOf("")
        private set

    var source: SourceMode by mutableStateOf(SourceMode.Local)
        private set
    var host: String by mutableStateOf("phao.local")
        private set
    var cloudURL: String by mutableStateOf("")
        private set
    var device: String by mutableStateOf("A")
        private set

    private var tick = 0
    private var localHistory = mutableListOf<HistorySample>()

    init {
        source = SourceMode.values().firstOrNull { it.key == prefs.getString("source", "local") } ?: SourceMode.Local
        host = prefs.getString("host", "phao.local") ?: "phao.local"
        cloudURL = prefs.getString("cloud", "") ?: ""
        device = prefs.getString("device", "A") ?: "A"
    }

    fun updateSource(mode: SourceMode) {
        if (mode == source) return
        source = mode
        prefs.edit().putString("source", mode.key).apply()
        history = emptyList()
        localHistory.clear()
        tick = 0
    }

    fun updateHost(value: String) {
        host = value
        prefs.edit().putString("host", value).apply()
    }

    fun updateCloudURL(value: String) {
        cloudURL = value
        prefs.edit().putString("cloud", value).apply()
    }

    fun updateDevice(value: String) {
        if (value == device) return
        device = value
        prefs.edit().putString("device", value).apply()
        history = emptyList()
        tick = 0
    }

    suspend fun run() {
        while (true) {
            refresh()
            delay(if (source == SourceMode.Cloud) 15_000L else 4_000L)
        }
    }

    suspend fun refresh() {
        val points = endpoints()
        if (points.isEmpty()) {
            statusText = if (source == SourceMode.Cloud) "Chưa có URL Apps Script" else "Chưa có địa chỉ trạm B"
            statusColor = Theme.amber
            return
        }
        for (endpoint in points) {
            try {
                val fresh = Api.get(endpoint).toSnapshot()
                snap = fresh
                usedEndpoint = endpoint
                lastUpdate = System.currentTimeMillis()
                statusColor = if (fresh.isStale) Theme.amber else Theme.green
                statusText = if (fresh.isStale) "Dữ liệu cũ ${agoText(fresh.ageSeconds)}" else "Đã kết nối"
                tick += 1
                appendLocal(fresh)
                if (source == SourceMode.Cloud && (tick == 1 || tick % 5 == 0)) {
                    loadCloudHistory()
                } else if (source == SourceMode.Local) {
                    history = localHistory.toList()
                }
                return
            } catch (_: Exception) {
                // thử endpoint kế tiếp
            }
        }
        statusText = "Mất kết nối"
        statusColor = Theme.red
    }

    private fun appendLocal(fresh: Snapshot) {
        if (fresh.tw == null && fresh.ph == null) return
        val sample = HistorySample(
            t = System.currentTimeMillis() / 1000,
            tw = fresh.tw,
            ph = fresh.ph,
            tds = fresh.tds,
            rn = fresh.rn
        )
        if (localHistory.lastOrNull()?.t == sample.t) return
        localHistory.add(sample)
        if (localHistory.size > 288) localHistory = localHistory.takeLast(288).toMutableList()
        if (source == SourceMode.Local) history = localHistory.toList()
    }

    private suspend fun loadCloudHistory() {
        val url = cloudHistoryURL ?: return
        try {
            history = Api.get(url, 12_000).toHistory()
        } catch (_: Exception) {
            // giữ lịch sử cũ
        }
    }

    private val cloudBase: String
        get() {
            var base = cloudURL.trim()
            if (base.isEmpty()) return ""
            if (!base.lowercase().startsWith("http")) base = "https://$base"
            return base.trimEnd('/')
        }

    private val cloudHistoryURL: String?
        get() {
            val base = cloudBase
            if (base.isEmpty()) return null
            val sep = if (base.contains("?")) "&" else "?"
            return "$base${sep}action=history&device=$device&n=120"
        }

    private fun endpoints(): List<String> {
        if (source == SourceMode.Cloud) {
            val base = cloudBase
            if (base.isEmpty()) return emptyList()
            return listOf("$base${if (base.contains("?")) "&" else "?"}action=latest&device=$device")
        }
        val hosts = mutableListOf<String>()
        val typed = host.trim()
        if (typed.isNotEmpty()) hosts.add(typed)
        for (fallback in listOf("phao.local", "aqua-b.local", "192.168.4.1")) {
            if (fallback !in hosts) hosts.add(fallback)
        }
        return hosts.map { h ->
            val base = if (h.startsWith("http")) h else "http://$h"
            "$base/api"
        }
    }

    val hasData: Boolean get() = snap != null
    val alerts: List<AlertInfo> get() = snap?.alerts ?: emptyList()
    val sensors: List<SensorReading> get() = snap?.sensors ?: emptyList()

    val sourceText: String
        get() {
            if (source == SourceMode.Cloud) return "Google Sheet · $device"
            val clean = usedEndpoint.replace("http://", "")
            return if (clean.isEmpty()) "LAN" else "LAN · $clean"
        }

    val onlineText: String
        get() = snap?.let { if (it.isStale) "Mất tín hiệu" else "Đang hoạt động" } ?: "Chưa có dữ liệu"
}

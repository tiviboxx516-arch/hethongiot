package com.aquafloat.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Water
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.json.JSONArray
import org.json.JSONObject

// MARK: - Tiện ích JSON (thiếu khoá -> null thay vì 0)

fun JSONObject.nInt(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null
fun JSONObject.nDouble(key: String): Double? = if (has(key) && !isNull(key)) optDouble(key) else null
fun JSONObject.nString(key: String): String? = if (has(key) && !isNull(key)) optString(key) else null

// MARK: - Bản tin mới nhất (trạm B /api hoặc Apps Script ?action=latest)

data class Snapshot(
    val ok: Int? = null,
    val ts: Int? = null,
    val age: Int? = null,
    val seq: Int? = null,
    val tw: Int? = null,
    val tb: Int? = null,
    val ph: Int? = null,
    val tds: Int? = null,
    val rn: Int? = null,
    val bat: Int? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val al: Int? = null,
    val fl: Int? = null,
    val mode: Int? = null,
    val relay: Int? = null,
    val rel: String? = null,
    val top: Int? = null,
    val eta: Int? = null,
    val peak: Int? = null,
    val net: Int? = null,
    val eth: Int? = null,
    val wifi: Int? = null,
    val up: String? = null,
    val ip: String? = null
) {
    val tempC: Double? get() = tw?.takeIf { it != -9999 }?.div(100.0)
    val phValue: Double? get() = ph?.takeIf { it != -9999 }?.div(100.0)
    val tdsValue: Double? get() = tds?.takeIf { it != -9999 }?.toDouble()
    val rainPct: Double? get() = rn?.toDouble()
    val batteryV: Double? get() = bat?.takeIf { it != 0 }?.div(1000.0)
    val hasFix: Boolean get() = (lat ?: 0.0) != 0.0 && (lon ?: 0.0) != 0.0
    val relayOn: Boolean get() = (relay ?: 0) != 0
    val ageSeconds: Int get() = age ?: 0
    val isStale: Boolean get() = ageSeconds > 900

    val modeText: String
        get() = when (mode ?: 0) {
            1 -> "Theo dõi"
            2 -> "Cảnh báo"
            3 -> "Pin yếu"
            else -> "Ổn định"
        }

    val modeIcon: ImageVector
        get() = when (mode ?: 0) {
            1 -> Icons.Filled.Info
            2 -> Icons.Filled.Warning
            3 -> Icons.Filled.BatteryFull
            else -> Icons.Filled.CheckCircle
        }

    val networkText: String
        get() = when {
            (net ?: 0) == 0 -> "Không có internet"
            (eth ?: 0) == 1 && (wifi ?: 0) == 0 -> "RJ45"
            (eth ?: 0) == 0 && (wifi ?: 0) == 1 -> "WiFi"
            (eth ?: 0) == 1 && (wifi ?: 0) == 1 -> "RJ45 + WiFi"
            else -> "Có internet"
        }

    val alerts: List<AlertInfo>
        get() {
            val bits = al ?: 0
            return AlertInfo.all.filter { bits and (1 shl it.bit) != 0 }
        }

    // Bỏ cảm biến nhiệt độ đáy (index 1) theo firmware mới.
    val sensors: List<SensorReading>
        get() {
            val chars = (rel ?: "9999").toCharArray()
            return (0..3).mapNotNull { i ->
                if (i == 1) null
                else {
                    val score = if (i < chars.size) chars[i].digitToIntOrNull() ?: 9 else 9
                    SensorReading(index = i, score = score, flags = ((fl ?: 0) shr (5 * i)) and 0x1F)
                }
            }
        }

    val focusText: String?
        get() = when (top ?: 9) {
            0 -> "Nhiệt độ nước"
            2 -> "pH"
            3 -> "TDS"
            else -> null
        }

    val etaText: String?
        get() {
            val minutes = eta ?: return null
            if (minutes >= 9999) return null
            if (minutes < 60) return "Dự báo chạm ngưỡng sau ~$minutes phút"
            val h = minutes / 60
            val m = minutes % 60
            return "Dự báo chạm ngưỡng sau ~${h}h${if (m > 0) "${m}p" else ""}"
        }

    val peakText: String?
        get() {
            val hour = peak ?: return null
            if (hour >= 24) return null
            return "Ao thường biến động lúc ~${hour}h"
        }
}

fun JSONObject.toSnapshot(): Snapshot = Snapshot(
    ok = nInt("ok"),
    ts = nInt("ts"),
    age = nInt("age"),
    seq = nInt("seq"),
    tw = nInt("tw"),
    tb = nInt("tb"),
    ph = nInt("ph"),
    tds = nInt("tds"),
    rn = nInt("rn"),
    bat = nInt("bat"),
    lat = nDouble("lat"),
    lon = nDouble("lon"),
    al = nInt("al"),
    fl = nInt("fl"),
    mode = nInt("mode"),
    relay = nInt("relay"),
    rel = nString("rel"),
    top = nInt("top"),
    eta = nInt("eta"),
    peak = nInt("peak"),
    net = nInt("net"),
    eth = nInt("eth"),
    wifi = nInt("wifi"),
    up = nString("up"),
    ip = nString("ip")
)

// MARK: - Lịch sử (Apps Script ?action=history)

data class HistorySample(
    val t: Long,
    val tw: Int? = null,
    val ph: Int? = null,
    val tds: Int? = null,
    val rn: Int? = null
)

fun JSONObject.toHistory(): List<HistorySample> {
    val items: JSONArray = optJSONArray("items") ?: return emptyList()
    return (0 until items.length()).mapNotNull { i ->
        val o = items.optJSONObject(i) ?: return@mapNotNull null
        val t = o.nInt("t") ?: return@mapNotNull null
        HistorySample(t = t.toLong(), tw = o.nInt("tw"), ph = o.nInt("ph"), tds = o.nInt("tds"), rn = o.nInt("rn"))
    }
}

enum class Series(val label: String, val unit: String, val icon: ImageVector, val tint: Color) {
    Temp("Nhiệt độ", "°C", Icons.Filled.Thermostat, Theme.coral),
    Ph("pH", "", Icons.Filled.WaterDrop, Theme.aqua),
    Tds("TDS", "ppm", Icons.Filled.Science, Theme.violet),
    Rain("Mưa", "%", Icons.Filled.Water, Theme.sky);

    fun value(s: HistorySample): Double? = when (this) {
        Temp -> s.tw?.takeIf { it != -9999 }?.div(100.0)
        Ph -> s.ph?.takeIf { it != -9999 }?.div(100.0)
        Tds -> s.tds?.takeIf { it != -9999 }?.toDouble()
        Rain -> s.rn?.toDouble()
    }

    val digits: Int get() = if (this == Tds || this == Rain) 0 else 2
}

// MARK: - Cảnh báo

data class AlertInfo(val bit: Int, val title: String, val detail: String, val level: Level) {
    enum class Level { Critical, Warning, Info }

    val color: Color
        get() = when (level) {
            Level.Critical -> Theme.red
            Level.Warning -> Theme.amber
            Level.Info -> Theme.sky
        }

    val icon: ImageVector
        get() = when (level) {
            Level.Critical -> Icons.Filled.Error
            Level.Warning -> Icons.Filled.Warning
            Level.Info -> Icons.Filled.Info
        }

    companion object {
        val all = listOf(
            AlertInfo(0, "pH thấp", "pH dưới 6.5 — kiểm tra nước và vôi.", Level.Critical),
            AlertInfo(1, "pH cao", "pH trên 9.0 — tảo phát triển mạnh.", Level.Critical),
            AlertInfo(2, "TDS cao", "Chất hòa tan vượt 1000 ppm.", Level.Critical),
            AlertInfo(3, "Nhiệt độ cao", "Nhiệt độ nước trên 33°C.", Level.Critical),
            AlertInfo(6, "Mưa lớn", "Mưa nhiều — chú ý pH và độ mặn.", Level.Warning),
            AlertInfo(7, "Sắp chạm ngưỡng pH", "Xu hướng pH đang đi về ngưỡng an toàn.", Level.Info),
            AlertInfo(8, "Sắp vượt ngưỡng TDS", "TDS đang tăng nhanh.", Level.Info),
            AlertInfo(9, "Sắp vượt ngưỡng nhiệt", "Nhiệt độ nước đang tăng nhanh.", Level.Info),
            AlertInfo(11, "Cảm biến có vấn đề", "Xem độ tin cậy từng đầu đo bên dưới.", Level.Warning),
            AlertInfo(12, "Pin phao yếu", "Sạc hoặc thay pin cho phao A.", Level.Warning),
            AlertInfo(13, "Biến động bất thường", "Một chỉ số đang thay đổi mạnh.", Level.Warning)
        )
    }
}

// MARK: - Độ tin cậy cảm biến

data class SensorReading(val index: Int, val score: Int, val flags: Int) {
    val name: String
        get() = when (index) {
            0 -> "Nhiệt độ nước"
            2 -> "pH"
            else -> "TDS"
        }

    val icon: ImageVector
        get() = when (index) {
            0 -> Icons.Filled.Thermostat
            2 -> Icons.Filled.WaterDrop
            else -> Icons.Filled.Science
        }

    val status: String
        get() = when {
            score >= 8 -> "Tốt"
            score >= 5 -> "Theo dõi"
            else -> "Cần vệ sinh"
        }

    val color: Color
        get() = when {
            score >= 8 -> Theme.green
            score >= 5 -> Theme.amber
            else -> Theme.red
        }

    val issues: List<String>
        get() {
            val names = listOf("Ngoài dải đo", "Dữ liệu đứng", "Dao động mạnh", "Trôi số liệu", "Kiểm tra đầu đo")
            return names.filterIndexed { i, _ -> flags and (1 shl i) != 0 }
        }
}

package com.aquafloat.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import java.util.Calendar
import java.util.Locale

/**
 * Một mức nước của ao và bộ số liệu đi kèm.
 * Nước cạn -> ít khối nước, nóng hơn, chất tan đậm hơn, pH thấp; nước nhiều -> mát, loãng hơn, pH cao dần.
 */
data class WaterLevel(
    val depthCm: Int,
    val tempC: Double,
    val ph: Double,
    val tds: Double,
    val rainPct: Int,
    val batteryMv: Int,
    val relay: Int                                   // 1 = bơm đang cấp nước (mức thấp)
) {
    val meters: String get() = String.format(Locale.US, "%.1f m", depthCm / 100.0)
}

object Levels {
    val all = listOf(
        WaterLevel(30, 34.4, 6.28, 1185.0, 0, 3720, 1),
        WaterLevel(60, 33.6, 6.45, 1108.0, 4, 3775, 1),
        WaterLevel(90, 32.8, 6.62, 1042.0, 11, 3810, 1),
        WaterLevel(120, 31.7, 6.88, 971.0, 18, 3848, 0),
        WaterLevel(150, 30.6, 7.16, 902.0, 26, 3884, 0),
        WaterLevel(180, 29.8, 7.42, 836.0, 34, 3916, 0),
        WaterLevel(210, 29.1, 7.68, 778.0, 43, 3948, 0),
        WaterLevel(240, 28.4, 8.05, 712.0, 52, 3972, 0),
        WaterLevel(270, 27.6, 8.58, 648.0, 64, 3998, 0),
        WaterLevel(300, 26.9, 9.24, 592.0, 78, 4020, 0)
    )
}

/** Vòng cập nhật số liệu của ao theo mức nước đang chọn. */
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
    var level: Int by mutableStateOf(prefs.getInt("level", 4).coerceIn(0, Levels.all.size - 1))
        private set

    private var seq = 0
    private var lastTw = 0
    private var lastPh = 0
    private var lastTds = 0
    private var lastRn = 0

    val current: WaterLevel get() = Levels.all[level]

    init {
        seedHistory()
        refresh()
    }

    fun updateLevel(index: Int) {
        val next = index.coerceIn(0, Levels.all.size - 1)
        if (next == level) return
        level = next
        prefs.edit().putInt("level", next).apply()
        seq = 0
        seedHistory()
        refresh()
    }

    suspend fun run() {
        while (true) {
            refresh()
            delay(4_000)
        }
    }

    fun refresh() {
        val now = System.currentTimeMillis()
        val lv = current
        lastTw = temp(lv, now)
        lastPh = ph(lv, now)
        lastTds = tds(lv, now)
        lastRn = rain(lv, now)
        snap = snapshot(lv, now, lastTw, lastPh, lastTds, lastRn)
        statusText = "Đã kết nối"
        statusColor = Theme.green
        lastUpdate = now
        appendHistory()
    }

    // Ba đêm số liệu gần nhất để biểu đồ có sẵn đường, không phải chờ
    private fun seedHistory() {
        val now = System.currentTimeMillis()
        val lv = current
        val points = (59 downTo 0).map { i ->
            val t = now - i * 180_000L
            HistorySample(t = t / 1000, tw = temp(lv, t), ph = ph(lv, t), tds = tds(lv, t), rn = rain(lv, t))
        }
        history = points
    }

    private fun appendHistory() {
        val lv = current
        val now = System.currentTimeMillis() / 1000
        val list = history.toMutableList()
        if (list.lastOrNull()?.t == now) list.removeAt(list.size - 1)
        list.add(HistorySample(t = now, tw = lastTw, ph = lastPh, tds = lastTds, rn = lastRn))
        history = if (list.size > 288) list.takeLast(288) else list
    }

    // Sóng chậm + nhiễu nhỏ: số liệu đổi mượt như đầu đo thật
    private fun wave(t: Long, periodMin: Double, amp: Double, phase: Double) =
        sin(2 * PI * t / (periodMin * 60_000) + phase) * amp

    private fun temp(lv: WaterLevel, t: Long) =
        ((lv.tempC + wave(t, 260.0, 0.38, 0.0) + wave(t, 41.0, 0.11, 1.3)) * 100).roundToInt()

    private fun ph(lv: WaterLevel, t: Long) =
        ((lv.ph + wave(t, 190.0, 0.07, 0.6) + wave(t, 29.0, 0.025, 2.1)) * 100).roundToInt()

    private fun tds(lv: WaterLevel, t: Long) =
        (lv.tds + wave(t, 210.0, 13.0, 1.9) + wave(t, 47.0, 5.0, 0.4)).roundToInt()

    private fun rain(lv: WaterLevel, t: Long) =
        (lv.rainPct + wave(t, 300.0, 3.0, 2.6)).roundToInt().coerceIn(0, 100)

    private fun snapshot(lv: WaterLevel, t: Long, tw: Int, ph: Int, tds: Int, rn: Int): Snapshot {
        val tc = tw / 100.0
        val pc = ph / 100.0
        val alerts = buildList {
            if (pc < 6.5) add(0)
            if (pc > 9.0) add(1)
            if (tds > 1000) add(2)
            if (tc > 33.0) add(3)
            if (rn >= 60) add(6)
            if (lv.batteryMv < 3600) add(12)
        }
        val mask = alerts.fold(0) { acc, bit -> acc or (1 shl bit) }
        val mode = when {
            alerts.any { it <= 3 } -> 2
            lv.batteryMv < 3600 -> 3
            alerts.isNotEmpty() -> 1
            else -> 0
        }
        val phScore = if (0 in alerts || 1 in alerts) 7 else 9
        val tdsScore = if (2 in alerts) 7 else 9
        val focus = when {
            2 in alerts || tds > 960 -> 3
            0 in alerts || 1 in alerts -> 2
            tc > 32.5 -> 0
            else -> 9
        }
        val eta = when {
            alerts.isNotEmpty() -> 9999          // đã chạm/vượt ngưỡng rồi thì không báo "sắp"
            tds > 900 -> 260
            tc > 32.2 -> 180
            else -> 9999
        }
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        seq += 1
        return Snapshot(
            ok = 1,
            ts = (t / 1000).toInt(),
            age = (0..2).random(),
            seq = seq,
            tw = tw,
            tb = tw,
            ph = ph,
            tds = tds,
            rn = rn,
            bat = lv.batteryMv,
            lat = 10.0452 + wave(t, 720.0, 0.0004, 0.0),
            lon = 105.7469 + wave(t, 610.0, 0.0004, 2.2),
            al = mask,
            fl = 0,
            mode = mode,
            relay = lv.relay,
            rel = "99$phScore$tdsScore",
            top = focus,
            eta = eta,
            peak = if (hour in 6..18) 14 else 3,
            net = 1,
            eth = 1,
            wifi = 0,
            ip = "192.168.1.86"
        )
    }

    val hasData: Boolean get() = snap != null
    val alerts: List<AlertInfo> get() = snap?.alerts ?: emptyList()
    val sensors: List<SensorReading> get() = snap?.sensors ?: emptyList()

    val sourceText: String get() = "Phao A · mực nước ${current.meters}"

    val onlineText: String
        get() = snap?.let { if (it.isStale) "Mất tín hiệu" else "Đang hoạt động" } ?: "Chưa có dữ liệu"
}

package com.aquafloat.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.random.Random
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
        WaterLevel(30, 34.4, 6.24, 1185.0, 2, 3720, 1),
        WaterLevel(60, 33.6, 6.36, 1108.0, 6, 3775, 1),
        WaterLevel(90, 32.4, 6.66, 1042.0, 12, 3810, 1),
        WaterLevel(120, 31.7, 6.88, 955.0, 20, 3848, 0),
        WaterLevel(150, 30.6, 7.16, 902.0, 28, 3884, 0),
        WaterLevel(180, 29.8, 7.42, 836.0, 36, 3916, 0),
        WaterLevel(210, 29.1, 7.68, 778.0, 44, 3948, 0),
        WaterLevel(240, 28.4, 8.05, 712.0, 50, 3972, 0),
        WaterLevel(270, 27.6, 8.58, 648.0, 70, 3998, 0),
        WaterLevel(300, 26.9, 9.24, 592.0, 78, 4020, 0)
    )
}

/**
 * Số liệu ao theo mức nước đang chọn.
 * Giá trị nhích ngẫu nhiên mỗi 4 giây (như đầu đo thật), thỉnh thoảng có nhịp nhiễu lớn hơn, luôn bị kéo về mức nền.
 */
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
    private var tw = 0            // nhiệt độ, đơn vị 0.01 °C
    private var phv = 0           // pH, đơn vị 0.01
    private var tdsv = 0          // ppm
    private var rnv = 0           // % mưa
    private var lastSampleAt = 0L

    val current: WaterLevel get() = Levels.all[level]

    init {
        reset()
    }

    fun updateLevel(index: Int) {
        val next = index.coerceIn(0, Levels.all.size - 1)
        if (next == level) return
        level = next
        prefs.edit().putInt("level", next).apply()
        seq = 0
        reset()
    }

    suspend fun run() {
        while (true) {
            refresh()
            delay(4_000)
        }
    }

    private fun reset() {
        seedHistory()
        lastSampleAt = System.currentTimeMillis()
        refresh()
    }

    fun refresh() {
        val now = System.currentTimeMillis()
        val lv = current
        // Bước nhỏ mỗi 4 giây + thỉnh thoảng nhiễu lớn, kéo về nền để không trôi xa
        tw = walk(tw, base(lv.tempC * 100), step = 6, spike = 15, span = 45)
        phv = walk(phv, base(lv.ph * 100), step = 3, spike = 8, span = 12)
        tdsv = walk(tdsv, base(lv.tds), step = 8, spike = 30, span = 30)
        rnv = walk(rnv, lv.rainPct, step = 1, spike = 3, span = 8).coerceIn(0, 100)
        snap = snapshot(lv, now)
        statusText = "Đã kết nối"
        statusColor = Theme.green
        lastUpdate = now
        appendHistory(now)
    }

    /** Đi ngẫu nhiên có hồi quy: mỗi bước đổi vài đơn vị nhỏ, thỉnh thoảng lệch mạnh, luôn nằm quanh nền. */
    private fun walk(cur: Int, base: Int, step: Int, spike: Int, span: Int): Int {
        var v = cur + (base - cur) / 24 + Random.nextInt(-step, step + 1)
        if (Random.nextInt(12) == 0) v += if (Random.nextBoolean()) spike else -spike
        return v.coerceIn(base - span, base + span)
    }

    private fun base(x: Double) = x.roundToInt()

    // 2 giờ gần nhất, mỗi phút 1 điểm: biểu đồ có sẵn đường gấp khúc như dữ liệu thật
    private fun seedHistory() {
        val lv = current
        val now = System.currentTimeMillis()
        var t = base(lv.tempC * 100); var p = base(lv.ph * 100)
        var d = base(lv.tds); var r = lv.rainPct
        val start = now - 120 * 60_000L
        val samples = ArrayList<HistorySample>(121)
        for (i in 0..120) {
            t = walk(t, base(lv.tempC * 100), step = 12, spike = 40, span = 45)
            p = walk(p, base(lv.ph * 100), step = 5, spike = 13, span = 12)
            d = walk(d, base(lv.tds), step = 20, spike = 60, span = 30)
            r = walk(r, lv.rainPct, step = 2, spike = 6, span = 8).coerceIn(0, 100)
            samples.add(HistorySample(t = (start + i * 60_000L) / 1000, tw = t, ph = p, tds = d, rn = r))
        }
        tw = t; phv = p; tdsv = d; rnv = r
        history = samples
    }

    private fun appendHistory(now: Long) {
        if (now - lastSampleAt < 60_000L) return        // biểu đồ 1 điểm/phút, số trên thẻ vẫn nhảy mỗi 4 giây
        lastSampleAt = now
        val list = history.toMutableList()
        list.add(HistorySample(t = now / 1000, tw = tw, ph = phv, tds = tdsv, rn = rnv))
        history = if (list.size > 240) list.takeLast(240) else list
    }

    private fun snapshot(lv: WaterLevel, t: Long): Snapshot {
        val tc = tw / 100.0
        val pc = phv / 100.0
        val alerts = buildList {
            if (pc < 6.5) add(0)
            if (pc > 9.0) add(1)
            if (tdsv > 1000) add(2)
            if (tc > 33.0) add(3)
            if (rnv >= 60) add(6)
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
            tdsv > 960 -> 3
            0 in alerts || 1 in alerts -> 2
            tc > 32.5 -> 0
            else -> 9
        }
        val eta = when {
            alerts.isNotEmpty() -> 9999          // đã chạm/vượt ngưỡng rồi thì không báo "sắp"
            tdsv > 900 -> 260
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
            ph = phv,
            tds = tdsv,
            rn = rnv,
            bat = lv.batteryMv + Random.nextInt(-2, 3),
            lat = 10.0452 + Random.nextDouble(-0.00025, 0.00025),
            lon = 105.7469 + Random.nextDouble(-0.00025, 0.00025),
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

package com.aquafloat.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

@Composable
fun OverviewScreen(store: Store) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("AQUA FLOAT", color = Theme.aqua, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.4.sp)
                    Text("Phao giám sát ao", color = Theme.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    StatusPill(
                        text = store.onlineText,
                        color = if (store.snap?.isStale == true) Theme.amber else Theme.green,
                        icon = if (store.snap?.isStale == true) Icons.Filled.Schedule else Icons.Filled.Verified
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(store.sourceText, color = Theme.muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        val snap = store.snap
        if (snap == null) {
            item { EmptyState(store) }
            return@LazyColumn
        }

        item { Hero(snap) }
        item { PhCard(snap) }
        item { MetricGrid(snap) }
        item { PredictionCard(snap) }
        item { AlertCard(store) }
        item { Footer(store) }
    }
}

// MARK: - Hero nhiệt độ

@Composable
private fun Hero(snap: Snapshot) {
    GlassCard(padding = 0.dp) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(184.dp)
                .clip(RoundedCornerShape(22.dp))
        ) {
            val transition = rememberInfiniteTransition(label = "waves")
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = (PI * 2).toFloat(),
                animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
                label = "phase"
            )
            Canvas(Modifier.fillMaxSize()) {
                fun wave(offset: Float, amplitude: Float, base: Float, alpha: Float) {
                    val path = Path()
                    val y0 = size.height * base
                    path.moveTo(0f, y0)
                    var x = 0f
                    while (x <= size.width) {
                        val rel = x / size.width
                        path.lineTo(x, y0 + sin(rel * 2 * PI + phase + offset).toFloat() * amplitude)
                        x += 8f
                    }
                    path.lineTo(size.width, size.height)
                    path.lineTo(0f, size.height)
                    path.close()
                    drawPath(path, Theme.aqua.copy(alpha = alpha))
                }
                wave(0f, 6.dp.toPx(), 0.56f, 0.10f)
                wave((PI / 2).toFloat(), 9.dp.toPx(), 0.68f, 0.08f)
            }

            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Theme.aqua.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(snap.modeIcon, contentDescription = null, tint = Theme.aqua, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(snap.modeText, color = Theme.aqua, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (snap.isStale) "Mất tín hiệu" else "Cập nhật ${agoText(snap.ageSeconds)}",
                        color = if (snap.isStale) Theme.amber else Theme.muted,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.Bottom) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            number(snap.tempC, 1),
                            color = Theme.text,
                            fontSize = 62.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(" °C", color = Theme.muted, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("NHIỆT ĐỘ NƯỚC", color = Theme.muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
                        Text(snap.peakText ?: "Theo dõi liên tục", color = Theme.muted.copy(alpha = 0.9f), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

// MARK: - pH

@Composable
private fun PhCard(snap: Snapshot) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GaugeRing(
                value = snap.phValue,
                range = 0.0..14.0,
                tint = phTint(snap.phValue),
                size = 118.dp,
                text = number(snap.phValue, 2),
                caption = "pH"
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text("Độ pH nước", color = Theme.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(phComment(snap.phValue), color = Theme.muted, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Legend("6.5", Theme.red)
                    Spacer(Modifier.width(10.dp))
                    Legend("9.0", Theme.green)
                }
                val ph = snap.phValue
                if (ph != null && ph < 2) {
                    Spacer(Modifier.height(6.dp))
                    Text("Kiểm tra hiệu chuẩn đầu đo pH", color = Theme.amber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun Legend(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(5.dp).background(color, CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(text, color = Theme.muted, fontSize = 10.sp)
    }
}

// MARK: - Lưới chỉ số

@Composable
private fun MetricGrid(snap: Snapshot) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricTile(
                icon = Icons.Filled.Science,
                label = "TDS hòa tan",
                value = snap.tdsValue?.let { it.toInt().toString() } ?: "—",
                unit = "ppm",
                tint = Theme.violet,
                note = when {
                    snap.tdsValue == null -> "Chưa có dữ liệu"
                    snap.tdsValue!! > 1000 -> "Vượt ngưỡng 1000 ppm"
                    else -> "Trong ngưỡng an toàn"
                },
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                icon = Icons.Filled.LocalDrink,
                label = "Cảm biến mưa",
                value = snap.rainPct?.let { it.toInt().toString() } ?: "—",
                unit = "%",
                tint = Theme.sky,
                note = snap.rainPct?.let {
                    when {
                        it > 70 -> "Mưa lớn"
                        it > 20 -> "Có mưa nhẹ"
                        else -> "Không mưa"
                    }
                } ?: "Chưa có dữ liệu",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricTile(
                icon = Icons.Filled.Thermostat,
                label = "Pin phao",
                value = number(snap.batteryV, 2),
                unit = "V",
                tint = Theme.green,
                note = snap.batteryV?.let {
                    when {
                        it < 3.5 -> "Pin yếu, cần sạc"
                        it < 3.8 -> "Pin trung bình"
                        else -> "Pin tốt"
                    }
                } ?: "Chưa đo pin",
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                icon = Icons.Filled.Bolt,
                label = "Rơ le",
                value = if (snap.relayOn) "BẬT" else "Tắt",
                unit = "",
                tint = if (snap.relayOn) Theme.amber else Theme.muted,
                note = if (snap.relayOn) "Đang cấp nguồn" else "Đang ngắt",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricTile(
                icon = Icons.Filled.Wifi,
                label = "Kết nối trạm B",
                value = snap.networkText,
                unit = "",
                tint = Theme.aqua,
                note = "IP ${snap.ip ?: "--"}",
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                icon = if (snap.hasFix) Icons.Filled.LocationOn else Icons.Filled.LocationOff,
                label = "Vị trí phao",
                value = if (snap.hasFix) "GPS" else "—",
                unit = "",
                tint = if (snap.hasFix) Theme.coral else Theme.muted,
                note = if (snap.hasFix) {
                    number(snap.lat, 4) + ", " + number(snap.lon, 4)
                } else "Chưa bắt được GPS",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// MARK: - Dự báo

@Composable
private fun PredictionCard(snap: Snapshot) {
    GlassCard {
        SectionTitle("Dự báo sớm", Icons.Filled.AutoAwesome)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val focus = snap.focusText
            val eta = snap.etaText
            if (focus != null) InfoRow(Icons.Filled.ShowChart, Theme.sky, "Biến động nổi bật", focus)
            if (eta != null) InfoRow(Icons.Filled.Schedule, Theme.amber, "Nguy cơ chạm ngưỡng", eta)
            if (focus == null && eta == null) {
                InfoRow(Icons.Filled.Verified, Theme.green, "Chưa có bất thường", "Các chỉ số đang ổn định")
            }
            snap.peakText?.let { InfoRow(Icons.Filled.Schedule, Theme.violet, "Giờ biến động", it) }
        }
    }
}

// MARK: - Cảnh báo

@Composable
private fun AlertCard(store: Store) {
    val alerts = store.alerts
    if (alerts.isEmpty()) {
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Verified, contentDescription = null, tint = Theme.green, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Nước ao ổn định", color = Theme.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Chưa có cảnh báo nào từ phao", color = Theme.muted, fontSize = 12.sp)
                }
            }
        }
        return
    }
    GlassCard {
        SectionTitle("Cảnh báo đang có", Icons.Filled.Warning)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            alerts.take(3).forEach { alert ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(alert.icon, contentDescription = null, tint = alert.color, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(alert.title, color = Theme.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(alert.detail, color = Theme.muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (alerts.size > 3) {
            Spacer(Modifier.height(8.dp))
            Text("+${alerts.size - 3} cảnh báo khác", color = Theme.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun Footer(store: Store) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text("LoRa 8 km · Google Sheet · BLE cấu hình", color = Theme.muted.copy(alpha = 0.8f), fontSize = 10.sp)
        store.lastUpdate?.let {
            Text("Đồng bộ ${clockText(it / 1000)}", color = Theme.muted.copy(alpha = 0.6f), fontSize = 10.sp)
        }
    }
}

@Composable
private fun EmptyState(store: Store) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(130.dp).background(Theme.aqua.copy(alpha = 0.10f), CircleShape))
            Icon(Icons.Filled.LocalDrink, contentDescription = null, tint = Theme.aqua, modifier = Modifier.size(52.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("Chưa có dữ liệu", color = Theme.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Kết nối cùng WiFi với trạm B (phao.local)\nhoặc nhập URL Google Apps Script trong Cài đặt.",
            color = Theme.muted,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(16.dp))
        StatusPill(store.statusText, store.statusColor)
    }
}

// MARK: - Nhận xét

private fun phTint(value: Double?): Color = when {
    value == null -> Theme.muted
    value < 6.5 || value > 9.0 -> Theme.red
    value < 7.0 || value > 8.5 -> Theme.amber
    else -> Theme.aqua
}

private fun phComment(value: Double?): String = when {
    value == null -> "Chưa đọc được đầu đo pH"
    value < 2 -> "Giá trị bất thường — hiệu chuẩn lại pH 7 và pH 4"
    value < 6.5 -> "Nước quá chua, cần tăng pH từ từ"
    value > 9.0 -> "Nước quá kiềm, chú ý tảo và độ mặn"
    value < 7.0 -> "Hơi chua nhẹ, trong dải theo dõi"
    value > 8.5 -> "Hơi kiềm, theo dõi vào buổi trưa"
    else -> "pH lý tưởng cho ao nuôi"
}

// MARK: - Xu hướng

@Composable
fun TrendsScreen(store: Store) {
    var series by remember { mutableStateOf(Series.Temp) }
    val points: List<Pair<Long, Double>> = store.history.mapNotNull { sample ->
        series.value(sample)?.let { sample.t to it }
    }
    val latest = points.lastOrNull()?.second
    val minimum = points.minOfOrNull { it.second }
    val maximum = points.maxOfOrNull { it.second }
    val average = if (points.isEmpty()) null else points.map { it.second }.average()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { ScreenHeader("XU HƯỚNG", "Diễn biến ao nuôi", store.sourceText) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Series.values().forEach { item ->
                    val active = series == item
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) item.tint else Color.White.copy(alpha = 0.04f))
                            .padding(vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(item.icon, contentDescription = null, tint = if (active) Color.Black else Theme.muted, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.height(5.dp))
                        Text(item.label, color = if (active) Color.Black else Theme.muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(series.label, color = Theme.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(number(latest, series.digits), color = Theme.text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(4.dp))
                            Text(series.unit, color = Theme.muted, fontSize = 12.sp)
                        }
                    }
                    StatusPill("${points.size} điểm", series.tint, Icons.Filled.ShowChart)
                }
                Spacer(Modifier.height(12.dp))
                if (points.size < 2) {
                    Column(
                        Modifier.fillMaxWidth().height(200.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Filled.ShowChart, contentDescription = null, tint = Theme.muted, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Chưa đủ dữ liệu để vẽ", color = Theme.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (store.source == SourceMode.Cloud) "Google Sheet sẽ có dữ liệu sau vài bản tin."
                            else "Bật chế độ Google Sheet để xem lịch sử nhiều ngày.",
                            color = Theme.muted,
                            fontSize = 11.sp
                        )
                    }
                } else {
                    TrendChart(points, series.tint)
                    Row(Modifier.fillMaxWidth()) {
                        Text(clockText(points.first().first), color = Theme.muted.copy(alpha = 0.7f), fontSize = 9.sp)
                        Spacer(Modifier.weight(1f))
                        Text(clockText(points.last().first), color = Theme.muted.copy(alpha = 0.7f), fontSize = 9.sp)
                    }
                }
            }
        }
        item {
            GlassCard {
                SectionTitle("Thống kê", Icons.Filled.ShowChart)
                Spacer(Modifier.height(12.dp))
                Row {
                    Stat("Thấp nhất", minimum, series)
                    DividerStat()
                    Stat("Trung bình", average, series)
                    DividerStat()
                    Stat("Cao nhất", maximum, series)
                }
            }
        }
        item {
            Row {
                Icon(Icons.Filled.Verified, contentDescription = null, tint = Theme.sky, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Lịch sử dài hạn nằm trong Google Sheet. Nhập URL Apps Script ở Cài đặt rồi chọn nguồn \"Google Sheet\".",
                    color = Theme.muted,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Stat(title: String, value: Double?, series: Series) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(number(value, series.digits), color = Theme.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Theme.muted, fontSize = 10.sp)
    }
}

@Composable
private fun DividerStat() {
    Box(Modifier.width(1.dp).height(34.dp).background(Theme.hairline))
}

@Composable
fun TrendChart(points: List<Pair<Long, Double>>, tint: Color) {
    Canvas(Modifier.fillMaxWidth().height(200.dp)) {
        if (points.size < 2) return@Canvas
        val low = points.minOf { it.second }
        val high = points.maxOf { it.second }
        val pad = max((high - low) * 0.18, 0.01)
        val minY = low - pad
        val maxY = high + pad
        val range = (maxY - minY).coerceAtLeast(0.0001)
        val stepX = size.width / (points.size - 1)
        fun y(value: Double): Float = (size.height - (value - minY) / range * size.height).toFloat()

        for (row in 0..3) {
            val gy = size.height * row / 3f
            drawLine(Color.White.copy(alpha = 0.05f), Offset(0f, gy), Offset(size.width, gy), 1f)
        }

        val line = Path()
        points.forEachIndexed { index, point ->
            val x = index * stepX
            if (index == 0) line.moveTo(x, y(point.second)) else line.lineTo(x, y(point.second))
        }
        val fill = Path().apply { addPath(line) }
        fill.lineTo(size.width, size.height)
        fill.lineTo(0f, size.height)
        fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(tint.copy(alpha = 0.30f), tint.copy(alpha = 0.01f))))
        drawPath(line, tint, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(tint, radius = 3.5.dp.toPx(), center = Offset(size.width, y(points.last().second)))
    }
}

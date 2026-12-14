package com.aquafloat.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

// MARK: - Cảnh báo

@Composable
fun AlertsScreen(store: Store) {
    val alerts = store.alerts
    val critical = alerts.count { it.level == AlertInfo.Level.Critical }
    val summaryColor = when {
        critical > 0 -> Theme.red
        alerts.isEmpty() -> Theme.green
        else -> Theme.amber
    }
    val summaryIcon = when {
        critical > 0 -> Icons.Filled.Error
        alerts.isEmpty() -> Icons.Filled.Verified
        else -> Icons.Filled.Warning
    }
    val summaryTitle = when {
        critical > 0 -> "Cần xử lý ngay"
        alerts.isEmpty() -> "Ao đang an toàn"
        else -> "Cần theo dõi"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { ScreenHeader("CẢNH BÁO", "An toàn ao nuôi", store.statusText) }
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(64.dp).background(summaryColor.copy(alpha = 0.14f), CircleShape))
                        Icon(summaryIcon, contentDescription = null, tint = summaryColor, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(summaryTitle, color = Theme.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (alerts.isEmpty()) "Không có cảnh báo từ phao. Các chỉ số nằm trong ngưỡng an toàn."
                            else "${alerts.size} cảnh báo, trong đó $critical mức nghiêm trọng.",
                            color = Theme.muted,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        if (alerts.isNotEmpty()) {
            item { SectionTitle("Chi tiết cảnh báo", Icons.Filled.Warning) }
            items(alerts) { alert ->
                GlassCard(padding = 14.dp) {
                    Row {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(alert.color.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(alert.icon, contentDescription = null, tint = alert.color, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(alert.title, color = Theme.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(alert.detail, color = Theme.muted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item { SectionTitle("Độ tin cậy cảm biến", Icons.Filled.Verified) }
        if (store.sensors.isEmpty()) {
            item {
                GlassCard {
                    Text("Chưa có dữ liệu cảm biến.", color = Theme.muted, fontSize = 12.sp)
                }
            }
        } else {
            items(store.sensors) { sensor ->
                GlassCard(padding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(sensor.icon, contentDescription = null, tint = sensor.color, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(sensor.name, color = Theme.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(sensor.status, color = sensor.color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(9.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.07f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth((sensor.score / 9f).coerceIn(0.02f, 1f))
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(sensor.color)
                        )
                    }
                    if (sensor.issues.isNotEmpty()) {
                        Spacer(Modifier.height(7.dp))
                        Text(sensor.issues.joinToString(" · "), color = Theme.amber, fontSize = 10.sp)
                    }
                }
            }
        }
        item {
            Text(
                "Điểm 8–9: tốt · 5–7: theo dõi · dưới 5: vệ sinh hoặc hiệu chuẩn lại đầu đo.",
                color = Theme.muted.copy(alpha = 0.8f),
                fontSize = 10.sp
            )
        }
    }
}

// MARK: - Thiết bị (BLE)

@Composable
fun DevicesScreen(ble: Ble) {
    var ssid by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var sheet by remember { mutableStateOf("") }
    var script by remember { mutableStateOf("") }
    var lowTrigger by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(ble.info) {
        val info = ble.info ?: return@LaunchedEffect
        ssid = info.ssid ?: ""
        sheet = info.sheet ?: ""
        script = info.script ?: ""
        lowTrigger = (info.rlow ?: 0) == 1
        password = ""
    }
    LaunchedEffect(ble.isConnected) {
        if (!ble.isConnected && !ble.isScanning) ble.startScan()
    }
    DisposableEffect(Unit) {
        onDispose { ble.stopScan() }
    }

    val deviceName = ble.info?.dev ?: ble.connectedName ?: ""
    val isDeviceA = deviceName.endsWith("-A")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                "THIẾT BỊ",
                "Cấu hình qua Bluetooth",
                "Tìm AQUA-A (phao) hoặc AQUA-B (trạm) ở gần điện thoại"
            )
        }

        if (!ble.isConnected) {
            item {
                GlassCard {
                    if (ble.bluetoothOff) {
                        Icon(Icons.Filled.Error, contentDescription = null, tint = Theme.amber, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Bluetooth đang tắt", color = Theme.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text("Bật Bluetooth trong Cài đặt Android rồi quay lại.", color = Theme.muted, fontSize = 12.sp)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Bluetooth, contentDescription = null, tint = Theme.aqua, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (ble.isScanning) "Đang tìm thiết bị…" else "Đã dừng quét",
                                color = Theme.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                if (ble.isScanning) "Dừng" else "Quét lại",
                                color = Theme.aqua,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable {
                                    if (ble.isScanning) ble.stopScan() else ble.startScan()
                                }
                            )
                        }
                        if (ble.findings.isEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                "Đưa điện thoại lại gần phao/trạm B.\nPhao A chỉ bật Bluetooth 10 phút sau khi cấp nguồn.",
                                color = Theme.muted,
                                fontSize = 11.sp
                            )
                        }
                    }
                    ble.errorText?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, color = Theme.amber, fontSize = 11.sp)
                    }
                }
            }
            items(ble.findings) { finding ->
                GlassCard(padding = 14.dp) {
                    Row(
                        Modifier.clickable { ble.connect(finding) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Theme.aqua.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (finding.name.contains("B")) Icons.Filled.Wifi else Icons.Filled.WaterDrop,
                                contentDescription = null,
                                tint = Theme.aqua,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(finding.name, color = Theme.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (finding.name.contains("B")) "Trạm nhận LoRa tại nhà" else "Phao A trên ao",
                                color = Theme.muted,
                                fontSize = 11.sp
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${finding.rssi} dBm", color = Theme.muted, fontSize = 11.sp)
                            Text("Kết nối", color = Theme.aqua, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            return@LazyColumn
        }

        // Đã kết nối
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(54.dp).background(Theme.aqua.copy(alpha = 0.14f), CircleShape))
                        Icon(Icons.Filled.Verified, contentDescription = null, tint = Theme.aqua, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(deviceName.ifEmpty { "Thiết bị" }, color = Theme.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Đã kết nối Bluetooth · FW ${ble.info?.fw ?: "—"}", color = Theme.muted, fontSize = 11.sp)
                        val ip = ble.info?.ip
                        if (!ip.isNullOrEmpty()) {
                            val netLabel = if ((ble.info?.net ?: 0) != 0) "có internet" else "chưa có internet"
                            Text("IP $ip · $netLabel", color = Theme.muted, fontSize = 10.sp)
                        }
                    }
                    Text(
                        "Ngắt",
                        color = Theme.red,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { ble.disconnect() }
                    )
                }
            }
        }

        // WiFi + Google Sheet
        item {
            GlassCard {
                SectionTitle("Kết nối & Google Sheet", Icons.Filled.Wifi)
                Spacer(Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    AquaField("WiFi (SSID)", ssid, { ssid = it }, placeholder = "Tên WiFi nhà", url = false)
                    // Quét mạng tại thiết bị: chọn từ danh sách thay vì gõ tay (đúng tên, đúng băng tần 2.4 GHz)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val scanning = ble.scanningWifi
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Theme.aqua.copy(alpha = if (scanning) 0.08f else 0.16f))
                                .clickable(enabled = !scanning) { ble.scanWifi() }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = null,
                                    tint = Theme.aqua,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    if (scanning) "Đang quét…" else "Quét WiFi",
                                    color = Theme.aqua,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (ble.wifiNets.isNotEmpty()) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "Chọn mạng bên dưới",
                                color = Theme.muted,
                                fontSize = 10.sp
                            )
                        }
                    }
                    ble.wifiNets.forEach { net ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (net.ssid == ssid) Theme.aqua.copy(alpha = 0.14f)
                                    else Color.White.copy(alpha = 0.04f)
                                )
                                .clickable { ssid = net.ssid }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (net.secure) Icons.Filled.Lock else Icons.Filled.Wifi,
                                contentDescription = null,
                                tint = if (net.ssid == ssid) Theme.aqua else Theme.muted,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                net.ssid,
                                color = Theme.text,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${net.rssi} dBm",
                                color = Theme.muted,
                                fontSize = 10.sp
                            )
                        }
                    }
                    AquaField("Mật khẩu WiFi", password, { password = it }, placeholder = "Để trống nếu không đổi", password = true)
                    AquaField("Link Google Sheet", sheet, { sheet = it }, placeholder = "https://docs.google.com/spreadsheets/d/…")
                    AquaField("URL Apps Script", script, { script = it }, placeholder = "https://script.google.com/macros/s/…/exec")
                    if (isDeviceA) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Rơ le kích mức thấp", color = Theme.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("Bật nếu module rơ le hoạt động ở mức LOW", color = Theme.muted, fontSize = 10.sp)
                            }
                            Switch(
                                checked = lowTrigger,
                                onCheckedChange = { lowTrigger = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.Black,
                                    checkedTrackColor = Theme.aqua,
                                    uncheckedThumbColor = Theme.muted,
                                    uncheckedTrackColor = Color.White.copy(alpha = 0.08f)
                                )
                            )
                        }
                    }
                }
            }
        }

        // Hiệu chuẩn pH (chỉ phao A)
        if (isDeviceA) {
            item {
                GlassCard {
                    SectionTitle("Hiệu chuẩn pH", Icons.Filled.WaterDrop)
                    Spacer(Modifier.height(12.dp))
                    val info = ble.info
                    if (info != null) {
                        Row {
                            ValuePill(String.format(Locale.US, "%.3f V", info.phv ?: 0.0), "Điện áp")
                            ValueDivider()
                            ValuePill(info.ph?.let { String.format(Locale.US, "%.2f", it) } ?: "—", "pH hiện tại")
                            ValueDivider()
                            ValuePill(String.format(Locale.US, "%.3f V", info.span ?: 0.0), "Chênh lệch")
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    Text(
                        "Ngâm đầu đo vào dung dịch chuẩn pH 7.0, bấm “pH 7”, rồi rửa sạch và làm lại với pH 4.0. Chênh lệch chuẩn khoảng 0.3–0.6V.",
                        color = Theme.muted,
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CalButton("pH 7.0", Theme.aqua, Modifier.weight(1f)) {
                            ble.calibrate("ph7")
                            scope.launch { delay(1500); ble.refreshInfo() }
                        }
                        CalButton("pH 4.0", Theme.violet, Modifier.weight(1f)) {
                            ble.calibrate("ph4")
                            scope.launch { delay(1500); ble.refreshInfo() }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.fillMaxWidth().clickable {
                            ble.set("calreset", "1")
                            scope.launch { delay(1000); ble.refreshInfo() }
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Đặt lại hiệu chuẩn mặc định (2.50 V / 3.00 V)",
                            color = Theme.muted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Hành động
        item {
            GlassCard {
                val info = ble.info
                if (info != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rơ le phao", color = Theme.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.clickable {
                            ble.set("relay", if ((info.relay ?: 0) == 1) "0" else "1")
                            scope.launch { delay(1000); ble.refreshInfo() }
                        }) {
                            StatusPill(
                                text = if ((info.relay ?: 0) == 1) "Đang BẬT" else "Đang tắt",
                                color = if ((info.relay ?: 0) == 1) Theme.amber else Theme.muted,
                                icon = Icons.Filled.PowerSettingsNew
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Theme.hairline))
                    Spacer(Modifier.height(12.dp))
                }
                GradientButton("Lưu & khởi động lại", Icons.Filled.Save) {
                    if (ssid.isNotEmpty()) ble.set("ssid", ssid)
                    if (password.isNotEmpty()) ble.set("pass", password)
                    if (sheet.isNotEmpty()) ble.set("sheet", sheet)
                    if (script.isNotEmpty()) ble.set("script", script)
                    if (isDeviceA) ble.set("rlow", if (lowTrigger) "1" else "0")
                    ble.save()
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GhostButton("Đọc lại", Icons.Filled.Refresh, Theme.aqua) { ble.refreshInfo() }
                    Spacer(Modifier.width(16.dp))
                    GhostButton("Khởi động lại", Icons.Filled.PowerSettingsNew, Theme.muted) { ble.send("REBOOT") }
                }
                if (ble.lastMessage.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        ble.lastMessage,
                        color = if (ble.lastMessage.startsWith("ERR")) Theme.red else Theme.green,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                ble.errorText?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = Theme.amber, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun RowScope.ValuePill(value: String, title: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Theme.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Theme.muted, fontSize = 9.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ValueDivider() {
    Box(Modifier.width(1.dp).height(30.dp).background(Theme.hairline))
}

@Composable
private fun CalButton(text: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.16f))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

// MARK: - Cài đặt

@Composable
fun SettingsScreen(store: Store) {
    var showGuide by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { ScreenHeader("CÀI ĐẶT", "Nguồn dữ liệu", "Chọn LAN tại nhà hoặc Google Sheet khi ở xa") }

        item {
            GlassCard {
                SectionTitle("Chế độ xem", Icons.Filled.Cloud)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SourceMode.values().forEach { mode ->
                        val active = store.source == mode
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (active) Brush.linearGradient(listOf(Theme.aqua, Theme.sky))
                                    else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.05f)))
                                )
                                .clickable { store.updateSource(mode) }
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (mode == SourceMode.Cloud) Icons.Filled.Cloud else Icons.Filled.Wifi,
                                    contentDescription = null,
                                    tint = if (active) Color.Black else Theme.text,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                if (active) Icon(Icons.Filled.Verified, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(mode.label, color = if (active) Color.Black else Theme.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                mode.detail,
                                color = (if (active) Color.Black else Theme.text).copy(alpha = 0.75f),
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        item {
            GlassCard {
                SectionTitle(if (store.source == SourceMode.Cloud) "Apps Script" else "Trạm B", Icons.Filled.Link)
                Spacer(Modifier.height(13.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (store.source == SourceMode.Local) {
                        AquaField("Địa chỉ trạm B", store.host, { store.updateHost(it) }, placeholder = "phao.local")
                        Text(
                            "Thường là phao.local khi điện thoại cùng WiFi. Nếu không vào được, nhập IP hiện trên màn hình trạm B.",
                            color = Theme.muted,
                            fontSize = 10.sp
                        )
                    } else {
                        AquaField("URL Apps Script (/exec)", store.cloudURL, { store.updateCloudURL(it) }, placeholder = "https://script.google.com/macros/s/…/exec")
                        Text("Thiết bị", color = Theme.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DeviceChip("Phao A", store.device == "A") { store.updateDevice("A") }
                            DeviceChip("Trạm B", store.device == "B") { store.updateDevice("B") }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(Theme.aqua)
                                .clickable {
                                    if (!testing) {
                                        testing = true
                                        scope.launch {
                                            store.refresh()
                                            testing = false
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    if (testing) "Đang kiểm tra…" else "Kiểm tra kết nối",
                                    color = Color.Black,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        StatusPill(store.statusText, store.statusColor)
                    }
                }
            }
        }

        item {
            GlassCard {
                Row(
                    Modifier.fillMaxWidth().clickable { showGuide = !showGuide },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "TẠO GOOGLE SHEET TRONG 3 PHÚT",
                        color = Theme.muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        if (showGuide) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        contentDescription = null,
                        tint = Theme.muted,
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (showGuide) {
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Step(1, "Tạo Google Sheet mới, đặt tên tuỳ ý. Dán link vào cấu hình BLE của A và B.")
                        Step(2, "Mở Tiện ích mở rộng → Apps Script, dán toàn bộ file cloud/apps-script.gs trong dự án.")
                        Step(3, "Triển khai → Tuỳ chọn triển khai mới → Ứng dụng web → Quyền: Mọi người.")
                        Step(4, "Copy URL kết thúc bằng /exec, dán vào đây và vào cấu hình BLE.")
                        Text(
                            "Firmware tự gửi bản tin lên Sheet; app đọc lại bằng action=latest và action=history.",
                            color = Theme.muted,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        item {
            GlassCard {
                SectionTitle("Về ứng dụng", Icons.Filled.WaterDrop)
                Spacer(Modifier.height(8.dp))
                Text("Aqua Float · phiên bản 1.2", color = Theme.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Phao A đo pH, TDS, nhiệt độ nước, mưa, GPS và gửi LoRa về trạm B. Trạm B hiển thị, đẩy Google Sheet và điều khiển rơ le. Lịch sử trên app chỉ lưu trong RAM, dữ liệu dài hạn nằm trong Google Sheet.",
                    color = Theme.muted,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = Theme.muted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Phao A chỉ bật Bluetooth 10 phút sau khi cấp nguồn.",
                        color = Theme.muted.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceChip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (active) Theme.aqua.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
            .border(1.dp, if (active) Theme.aqua.copy(alpha = 0.4f) else Theme.hairline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (active) Theme.aqua else Theme.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun Step(index: Int, text: String) {
    Row {
        Box(
            Modifier.size(22.dp).background(Theme.aqua.copy(alpha = 0.13f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("$index", color = Theme.aqua, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = Theme.text.copy(alpha = 0.9f), fontSize = 11.sp)
    }
}

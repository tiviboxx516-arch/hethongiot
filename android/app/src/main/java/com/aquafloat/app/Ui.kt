package com.aquafloat.app

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.max

object Theme {
    val bg = Color(0xFF04141C)
    val bgDeep = Color(0xFF021018)
    val surface = Color(0xFF0B2731)
    val aqua = Color(0xFF35E3C6)
    val sky = Color(0xFF55B8FF)
    val violet = Color(0xFF9C8BFF)
    val coral = Color(0xFFFF9A73)
    val amber = Color(0xFFFFC65C)
    val red = Color(0xFFFF6577)
    val green = Color(0xFF51E39B)
    val text = Color(0xFFEDF9F9)
    val muted = Color(0xFF82A6B0)
    val hairline = Color.White.copy(alpha = 0.08f)
}

@Composable
fun AquaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Theme.aqua,
            onPrimary = Color.Black,
            secondary = Theme.sky,
            background = Theme.bg,
            onBackground = Theme.text,
            surface = Theme.surface,
            onSurface = Theme.text
        ),
        content = content
    )
}

// Nền chuyển động: gradient tối + 3 quầng sáng trôi chậm.
@Composable
fun AppBackground() {
    val transition = rememberInfiniteTransition(label = "bg")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(14000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "drift"
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Theme.bgDeep, Theme.bg, Color(0xFF062A33))))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun blob(cx: Float, cy: Float, r: Float, color: Color) {
                drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center = Offset(cx, cy), radius = r), radius = r, center = Offset(cx, cy))
            }
            blob(w * (0.82f - 0.22f * drift), h * (0.06f + 0.10f * drift), w * 0.62f, Theme.aqua.copy(alpha = 0.20f))
            blob(w * (0.12f + 0.20f * drift), h * (0.62f - 0.12f * drift), w * 0.55f, Theme.sky.copy(alpha = 0.16f))
            blob(w * (0.5f + 0.05f * drift), h * (0.3f + 0.05f * drift), w * 0.42f, Theme.violet.copy(alpha = 0.10f))
        }
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Theme.surface.copy(alpha = 0.55f))
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.01f))))
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.03f))), shape)
            .padding(padding),
        content = content
    )
}

@Composable
fun ScreenHeader(kicker: String, title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(kicker, color = Theme.aqua, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp)
        Spacer(Modifier.height(4.dp))
        Text(title, color = Theme.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(subtitle, color = Theme.muted, fontSize = 11.sp)
    }
}

@Composable
fun SectionTitle(text: String, icon: ImageVector? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Theme.aqua, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text.uppercase(), color = Theme.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
    }
}

@Composable
fun StatusPill(text: String, color: Color, icon: ImageVector? = null) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.28f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(11.dp))
        } else {
            Box(Modifier.size(6.dp).background(color, CircleShape))
        }
        Spacer(Modifier.width(6.dp))
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun GaugeRing(
    value: Double?,
    range: ClosedRange<Double>,
    tint: Color,
    size: Dp = 118.dp,
    stroke: Dp = 11.dp,
    text: String,
    caption: String
) {
    val target = if (value == null) 0f else (((value - range.start) / (range.endInclusive - range.start)).coerceIn(0.0, 1.0)).toFloat()
    val progress by animateFloatAsState(target, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "gauge")
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val inner = Size(this.size.width - sw, this.size.height - sw)
            val topLeft = Offset(sw / 2, sw / 2)
            drawArc(Color.White.copy(alpha = 0.07f), 0f, 360f, false, topLeft = topLeft, size = inner, style = Stroke(sw))
            drawArc(
                brush = Brush.sweepGradient(listOf(tint.copy(alpha = 0.35f), tint, tint.copy(alpha = 0.75f))),
                startAngle = -90f,
                sweepAngle = 360f * max(0.02f, progress),
                useCenter = false,
                topLeft = topLeft,
                size = inner,
                style = Stroke(sw, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = Theme.text, fontSize = (size.value * 0.25f).sp, fontWeight = FontWeight.Bold)
            Text(caption, color = Theme.muted, fontSize = 11.sp)
        }
    }
}

@Composable
fun MetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    unit: String,
    tint: Color,
    note: String? = null,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier = modifier) {
        Row {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = Theme.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(3.dp))
            Text(unit, color = Theme.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        Text(label, color = Theme.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        if (note != null) {
            Spacer(Modifier.height(2.dp))
            Text(note, color = Theme.muted.copy(alpha = 0.85f), fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun AquaField(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    password: Boolean = false,
    url: Boolean = true
) {
    Column {
        Text(title, color = Theme.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Theme.text, fontSize = 13.sp),
            cursorBrush = SolidColor(Theme.aqua),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (url) KeyboardType.Uri else KeyboardType.Text,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color.Black.copy(alpha = 0.22f))
                        .border(1.dp, Theme.hairline, RoundedCornerShape(11.dp))
                        .padding(horizontal = 12.dp, vertical = 11.dp)
                ) {
                    if (value.isEmpty()) {
                        Text(placeholder, color = Theme.muted.copy(alpha = 0.7f), fontSize = 13.sp)
                    }
                    inner()
                }
            }
        )
    }
}

@Composable
fun InfoRow(icon: ImageVector, color: Color, title: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(color.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, color = Theme.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text(value, color = Theme.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun GradientButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(Theme.aqua, Theme.sky)))
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GhostButton(text: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))

fun number(value: Double?, digits: Int = 1, fallback: String = "—"): String =
    if (value == null) fallback else String.format(Locale.US, "%.${digits}f", value)

fun agoText(seconds: Int): String = when {
    seconds < 60 -> "$seconds giây trước"
    seconds < 3600 -> "${seconds / 60} phút trước"
    else -> "${seconds / 3600} giờ trước"
}

fun clockText(epochSeconds: Long): String =
    java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(epochSeconds * 1000))

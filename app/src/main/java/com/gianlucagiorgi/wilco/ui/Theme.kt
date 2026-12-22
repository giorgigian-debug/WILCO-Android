package com.gianlucagiorgi.wilco.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Accent = Color(0xFFFF9500)
val Card = Color(0xFF1C1C1E)
val Card2 = Color(0xFF2C2C2E)
val Dim = Color(0xFF8E8E93)
val NowRed = Color(0xFFFF3B30)
val Ok = Color(0xFF34C759)

@Composable
fun WilcoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, onPrimary = Color.Black, secondary = Accent, background = Color.Black,
            surface = Card, onSurface = Color.White, surfaceVariant = Card2, onBackground = Color.White,
        ),
        content = content,
    )
}

/** Intestazione di sezione come su iPhone: icona + TITOLO arancione tra due linee. */
@Composable
fun SectionHeader(title: String, icon: ImageVector? = null, count: Int? = null, color: Color = Accent) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f), color = color.copy(alpha = 0.4f))
        Spacer(Modifier.width(10.dp))
        icon?.let { Icon(it, null, tint = color, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
        Text(title.uppercase(), color = color, fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 1.sp)
        count?.let {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.clip(CircleShape).background(color).padding(horizontal = 7.dp, vertical = 1.dp)) {
                Text("$it", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        HorizontalDivider(Modifier.weight(1f), color = color.copy(alpha = 0.4f))
    }
}

@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).padding(16.dp), content = content)
}

@Composable
fun Pill(text: String, icon: ImageVector?, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // sui telefoni stretti: prima via l'icona, poi testo un po' più piccolo, mai parole tagliate
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val textW = with(density) { measurer.measure(text, androidx.compose.ui.text.TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)).size.width.toDp() }
        val fixed = constraints.minWidth == constraints.maxWidth && constraints.hasBoundedWidth
        val room = if (constraints.hasBoundedWidth) maxWidth else 10_000.dp
        val withIcon = icon != null && room >= textW + 24.dp + 19.dp
        val small = room < textW + 24.dp
        Row(
            (if (fixed) Modifier.fillMaxWidth() else Modifier).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.18f))
                .clickable(onClick = onClick).padding(horizontal = if (small) 6.dp else 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            if (withIcon) { Icon(icon!!, null, tint = color, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(4.dp)) }
            Text(text, color = color, fontWeight = FontWeight.SemiBold, fontSize = if (small) 12.sp else 14.sp, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
fun BigButton(text: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp))
            .background(if (enabled) Accent else Card2).clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        icon?.let { Icon(it, null, tint = if (enabled) Color.Black else Dim); Spacer(Modifier.width(8.dp)) }
        Text(text, color = if (enabled) Color.Black else Dim, fontWeight = FontWeight.Black, fontSize = 17.sp)
    }
}

/** Casella di spunta: quadrata per gli eventi, tonda per le attività, colore del calendario. */
@Composable
fun CheckBox(color: Color, done: Boolean, round: Boolean, onClick: () -> Unit) {
    val shape = if (round) CircleShape else RoundedCornerShape(6.dp)
    Box(
        Modifier.size(26.dp).clip(shape).background(if (done) color else Color.Transparent)
            .border(2.5.dp, color, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(Icons.Default.Check, null, tint = Color.Black, modifier = Modifier.size(18.dp)) }
}

/** Risposta dell'Assistente: sintesi, orari in colonna, giorni come intestazioni, avvisi evidenziati. */
@Composable
fun AnswerView(text: String) {
    var first = true
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        text.lines().map { it.trim().replace("**", "").trimStart('#').trim() }.filter { it.isNotEmpty() }.forEach { l ->
            val low = l.lowercase()
            when {
                low.startsWith("attenzione") || l.startsWith("⚠") -> {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Accent.copy(alpha = 0.14f)).padding(10.dp)) {
                        Icon(Icons.Default.Warning, null, tint = Accent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                        Text(l.substringAfter(":", l).trim(), fontWeight = FontWeight.Medium, fontSize = 15.sp)
                    }
                    first = false
                }
                listOf("- ", "• ", "* ", "– ").any { l.startsWith(it) } -> {
                    val s = l.drop(2).trim()
                    val m = Regex("^(\\d{1,2}[:.]\\d{2}(?:\\s*[-–]\\s*\\d{1,2}[:.]\\d{2})?)\\s*[:–-]?\\s+(.+)$").find(s)
                    val (time, title) = when {
                        s.lowercase().startsWith("tutto il giorno") -> "GIORNO" to s.drop(15).trimStart(':', ' ', '-', '–')
                        m != null -> m.groupValues[1].replace(".", ":").replace(" ", "") to m.groupValues[2]
                        else -> null to s
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        if (time != null) Text(time, color = Accent, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                            fontSize = 15.sp, modifier = Modifier.width(64.dp), maxLines = 1, overflow = TextOverflow.Clip)
                        else Box(Modifier.padding(top = 8.dp, end = 10.dp).size(6.dp).clip(CircleShape).background(Accent))
                        Text(title, fontSize = 16.sp)
                    }
                    first = false
                }
                l.endsWith(":") && l.length < 40 && !first ->
                    Text(l.dropLast(1).uppercase(), color = Accent, fontWeight = FontWeight.Black, fontSize = 12.sp,
                        letterSpacing = 0.6.sp, modifier = Modifier.padding(top = 6.dp))
                first -> { Text(l, fontWeight = FontWeight.SemiBold, fontSize = 19.sp); first = false }
                else -> Text(l, color = Dim, fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun Caption(text: String) = Text(text, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))

@Composable
fun Tile(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Card2).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontWeight = FontWeight.Black, fontSize = 24.sp, maxLines = 1)
        Text(label.uppercase(), color = Dim, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
    }
}

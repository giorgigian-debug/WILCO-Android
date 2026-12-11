package com.gianlucagiorgi.wilco.ui

import android.content.ContentUris
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gianlucagiorgi.wilco.Nav
import com.gianlucagiorgi.wilco.Sheet
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.AgendaItem
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.LocalTask
import com.gianlucagiorgi.wilco.data.Store
import com.gianlucagiorgi.wilco.widget.AgendaWidget
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

@Composable
fun AgendaScreen() {
    val ctx = LocalContext.current
    val v = storeVersion()
    var month by remember { mutableStateOf(YearMonth.now()) }
    var day by remember { mutableStateOf(LocalDate.now()) }
    var gridOpen by remember { mutableStateOf(true) }
    var adding by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<AgendaItem?>(null) }

    val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val last = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    val monthItems = remember(v, month) { Agenda.items(ctx, first, last) }
    val busyDays = remember(monthItems) { monthItems.map { it.day }.toSet() }
    val dayItems = remember(v, day) { Agenda.items(ctx, day, day) }
    val overdue = remember(v, day) { if (day == LocalDate.now()) Agenda.overdue() else emptyList() }
    val deadlines = remember(v) { Store.tasks.value.filter { it.deadline && !it.done && it.due != null }.sortedBy { it.due } }
    LaunchedEffect(v) { AgendaWidget.refresh(ctx) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clickable { gridOpen = !gridOpen }, verticalAlignment = Alignment.CenterVertically) {
                        Text(month.atDay(1).format(Fmt.monthYear).uppercase().replace(".", ""), fontSize = 40.sp, fontWeight = FontWeight.Light)
                        Icon(if (gridOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = Accent, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton({ searching = true }) { Icon(Icons.Default.Search, "Cerca", tint = Color.White) }
                    IconButton({ month = YearMonth.now(); day = LocalDate.now() }) { Icon(Icons.Default.CalendarMonth, "Oggi", tint = Color.White) }
                    IconButton({ Nav.sheet.value = Sheet.SETTINGS }) { Icon(Icons.Default.Settings, "Impostazioni", tint = Color.White) }
                }
            }
            if (gridOpen) item {
                MonthGrid(month, day, busyDays, onDay = { day = it }, onSwipe = { month = month.plusMonths(it.toLong()) })
            }
            item { DayCard(day, dayItems, overdue, onOpen = { open = it }) }
            if (deadlines.isNotEmpty()) item {
                CardBox(Modifier.padding(top = 12.dp)) {
                    deadlines.take(5).forEachIndexed { i, t ->
                        Row(Modifier.fillMaxWidth().clickable { Nav.tab.value = 1 }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.HourglassBottom, null, tint = Accent, modifier = Modifier.size(20.dp))
                            Text("${i + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp))
                            Text(t.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(Fmt.inDays(t.due!!), color = Accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(96.dp)) }
        }
        FloatingActionButton(
            onClick = { adding = true }, containerColor = Accent, contentColor = Color.Black, shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).size(64.dp),
        ) { Icon(Icons.Default.Add, "Nuovo impegno", modifier = Modifier.size(34.dp)) }
    }
    if (adding) AddSheet(day) { adding = false }
    if (searching) SearchSheet { searching = false }
    open?.let { ItemSheet(it) { open = null } }
}

@Composable
private fun MonthGrid(month: YearMonth, selected: LocalDate, busy: Set<LocalDate>, onDay: (LocalDate) -> Unit, onSwipe: (Int) -> Unit) {
    val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val today = LocalDate.now()
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(28.dp)) {}
            listOf("lun", "mar", "mer", "gio", "ven", "sab", "dom").forEach {
                Text(it, color = Dim, fontSize = 15.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        val lastDay = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        val weeks = ((java.time.temporal.ChronoUnit.DAYS.between(first, lastDay) + 1) / 7).toInt()
        for (w in 0 until weeks) {
            val weekStart = first.plusWeeks(w.toLong())
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${weekStart.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}", color = Dim, fontSize = 12.sp, modifier = Modifier.width(28.dp))
                for (i in 0 until 7) {
                    val x = weekStart.plusDays(i.toLong())
                    val inMonth = x.month == month.month
                    val isSel = x == selected
                    Box(Modifier.weight(1f).aspectRatio(1.2f), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape)
                                .background(if (isSel) Accent else Color.Transparent)
                                .clickable { onDay(x) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${x.dayOfMonth}", fontSize = 22.sp,
                                fontWeight = if (busy.contains(x) || x == today) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    isSel -> Color.Black
                                    !inMonth -> if (busy.contains(x)) Accent.copy(alpha = 0.45f) else Dim
                                    busy.contains(x) -> Accent
                                    else -> Color.White
                                },
                            )
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("‹ mese prima", color = Dim, modifier = Modifier.clickable { onSwipe(-1) }.padding(8.dp))
            Text("mese dopo ›", color = Dim, modifier = Modifier.clickable { onSwipe(1) }.padding(8.dp))
        }
    }
}

@Composable
private fun DayCard(day: LocalDate, items: List<AgendaItem>, overdue: List<LocalTask>, onOpen: (AgendaItem) -> Unit) {
    val now = LocalDateTime.now()
    val done = items.count { it.done }
    val meetings = items.count { it.isMeeting }
    val vtc = items.count { it.isMeeting && it.isVideoCall }
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Fmt.relDay(day), fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (items.isNotEmpty()) Text("$done/${items.size} fatti", color = Accent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        if (items.isNotEmpty()) {
            LinearProgressIndicator(
                progress = { done.toFloat() / items.size }, color = Accent, trackColor = Card2,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
            )
            Text("Totale: ${items.size - meetings} task" + (if (meetings > 0) " · $meetings riunion${if (meetings == 1) "e" else "i"}" + (if (vtc > 0) " ($vtc VTC)" else "") else ""),
                color = Accent, fontWeight = FontWeight.SemiBold)
        }
        if (overdue.isNotEmpty()) {
            Text("ARRETRATI", color = NowRed, fontWeight = FontWeight.Black, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            overdue.forEach { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheckBox(Accent, false, true) { Store.upsert(t.copy(done = true, completedAt = System.currentTimeMillis())) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title.uppercase(), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Fmt.relDay(t.due!!), color = NowRed, fontSize = 13.sp)
                    }
                    Pill("Oggi", Icons.Default.WbSunny, Accent) { Store.upsert(t.copy(due = LocalDate.now())) }
                }
            }
        }
        if (items.isEmpty() && overdue.isEmpty()) Text("Niente in agenda. Tocca + per aggiungere.", color = Dim, modifier = Modifier.padding(vertical = 12.dp))
        var lineDrawn = day != LocalDate.now()
        Spacer(Modifier.height(6.dp))
        items.forEach { it ->
            if (!lineDrawn && it.hasTime && !it.allDay && it.start.isAfter(now)) { lineDrawn = true; NowLine(now.toLocalTime()) }
            ItemRow(it, onOpen)
        }
        if (!lineDrawn) NowLine(now.toLocalTime())
    }
}

@Composable
private fun NowLine(t: LocalTime) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t.format(Fmt.time), color = NowRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Box(Modifier.padding(start = 6.dp).size(8.dp).clip(CircleShape).background(NowRed))
        Box(Modifier.weight(1f).height(2.dp).background(NowRed))
    }
}

@Composable
fun ItemRow(it: AgendaItem, onOpen: (AgendaItem) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onOpen(it) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CheckBox(Color(it.color), it.done, it.kind == AgendaItem.Kind.TASK) { Agenda.toggle(it) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(it.displayTitle, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (it.done) Dim else Color.White, textDecoration = if (it.done) TextDecoration.LineThrough else null)
            Row {
                Text(if (it.hasTime && !it.allDay) it.start.format(Fmt.time) else "Tutto il giorno", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(it.calendar, color = Dim, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

/** Dettagli: Fatto, Sposta, Domani, Elimina, Apri nel calendario. */
@Composable
fun ItemSheet(ai: AgendaItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val task = ai.taskId?.let { Store.task(it) }
    FullSheet("Dettagli", onClose, "Fine") {
        item {
            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CheckBox(Color(ai.color), ai.done, ai.kind == AgendaItem.Kind.TASK) { Agenda.toggle(ai); onClose() }
                    Spacer(Modifier.width(12.dp))
                    Text(ai.displayTitle, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Text(Fmt.cap(ai.start.format(DateTimeFormatter.ofPattern("EEE d MMM", Fmt.it))) +
                    if (ai.hasTime && !ai.allDay) " · " + ai.start.format(Fmt.time) + "–" + ai.end.format(Fmt.time) else " · tutto il giorno",
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(ai.calendar, color = Dim)
                ai.location?.takeIf { it.isNotBlank() }?.let { Text(it, color = Dim) }
                task?.notes?.let { Text(it, color = Dim, modifier = Modifier.padding(top = 6.dp)) }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (ai.done) "Non fatto" else "Fatto", Icons.Default.Check, Ok) { Agenda.toggle(ai); onClose() }
                Pill("Domani", Icons.Default.WbSunny, Accent) { Agenda.reschedule(ctx, ai, ai.day.plusDays(1)); onClose() }
                Pill("Sposta", Icons.Default.Event, Color(0xFF0A84FF)) { pickDate(ctx, ai.day) { Agenda.reschedule(ctx, ai, it); onClose() } }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ai.eventId != null) Pill("Apri nel calendario", Icons.Default.CalendarMonth, Dim) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ai.eventId)))
                }
                Pill("Elimina", Icons.Default.Delete, NowRed) {
                    if (ai.taskId != null) Store.remove(ai.taskId) else ai.eventId?.let { Agenda.deleteEvent(ctx, it) }
                    onClose()
                }
            }
        }
    }
}

/** Nuovo impegno: scrivi come parli ("Dentista domani alle 15") oppure compila a mano. */
@Composable
fun AddSheet(day: LocalDate, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val cals = remember { Agenda.calendars(ctx).filter { it.writable } }
    var text by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(day) }
    var time by remember { mutableStateOf<LocalTime?>(null) }
    var cal by remember { mutableStateOf(Store.str("add.cal").toLongOrNull() ?: -1L) }   // -1 = attività di WILCO
    var deadline by remember { mutableStateOf(false) }
    LaunchedEffect(text) {
        QuickParse.parse(text)?.let { p -> p.date?.let { date = it }; p.time?.let { time = it }; if (p.deadline) deadline = true }
    }
    FullSheet("Nuovo impegno", onClose, "Annulla") {
        item {
            Field(text, { text = it }, "Dentista domani alle 15")
            Caption("Scrivi o detta come parli: WILCO capisce giorno e ora. Oppure sistema qui sotto.")
            CardBox {
                ValueRow("Quando", Fmt.cap(date.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Fmt.it)))) { pickDate(ctx, date) { date = it } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Con orario", fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Switch(time != null, { on -> time = if (on) LocalTime.of(9, 0) else null }, colors = SwitchDefaults.colors(checkedTrackColor = Ok))
                }
                time?.let { t -> ValueRow("Alle", t.format(Fmt.time)) { pickTime(ctx, t) { time = it } } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("È una scadenza", fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Switch(deadline, { deadline = it }, colors = SwitchDefaults.colors(checkedTrackColor = Ok))
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("DOVE", color = Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
            CardBox {
                CalRow("Attività di WILCO", Accent, cal == -1L) { cal = -1L }
                cals.forEach { c -> CalRow(c.name, Color(c.color), cal == c.id) { cal = c.id } }
            }
            Spacer(Modifier.height(16.dp))
            BigButton("Aggiungi", Icons.Default.Add, enabled = QuickParse.clean(text).isNotBlank()) {
                val title = QuickParse.clean(text)
                Store.setStr("add.cal", cal.toString())
                if (cal == -1L || deadline) Store.upsert(LocalTask(title = title, due = date, time = time, deadline = deadline))
                else Agenda.addEvent(ctx, cal, title, date, time)
                onClose()
            }
        }
    }
}

@Composable
private fun CalRow(name: String, color: Color, sel: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Text(name, modifier = Modifier.weight(1f))
        if (sel) Icon(Icons.Default.Check, null, tint = Accent)
    }
}

/** Capisce data e ora da una frase in italiano. */
object QuickParse {
    data class Parsed(val date: LocalDate?, val time: LocalTime?, val deadline: Boolean)
    private val days = listOf("lunedì", "martedì", "mercoledì", "giovedì", "venerdì", "sabato", "domenica")
    private val months = listOf("gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno", "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre")

    fun parse(s: String): Parsed? {
        val t = s.lowercase()
        if (t.isBlank()) return null
        val today = LocalDate.now()
        var date: LocalDate? = when {
            Regex("\\bdopodomani\\b").containsMatchIn(t) -> today.plusDays(2)
            Regex("\\bdomani\\b").containsMatchIn(t) -> today.plusDays(1)
            Regex("\\boggi\\b").containsMatchIn(t) -> today
            else -> null
        }
        days.forEachIndexed { i, d ->
            if (Regex("\\b" + d.dropLast(1) + "[ìi]?\\b").containsMatchIn(t)) date = today.with(TemporalAdjusters.next(DayOfWeek.of(i + 1)))
        }
        Regex("\\b(?:il |l')?(\\d{1,2})(?:\\s+(" + months.joinToString("|") + ")|/(\\d{1,2}))?\\b(?!\\s*[:.]\\d)").find(t)?.let { m ->
            val n = m.groupValues[1].toInt()
            val mo = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { months.indexOf(it) + 1 } ?: m.groupValues[3].toIntOrNull()
            if (n in 1..31 && (mo != null || t.contains("il $n") || t.contains("entro il $n"))) {
                var d = runCatching { LocalDate.of(today.year, mo ?: today.monthValue, n) }.getOrNull()
                if (d != null && d.isBefore(today)) d = if (mo == null) d.plusMonths(1) else d.plusYears(1)
                if (d != null) date = d
            }
        }
        val time = Regex("\\balle?\\s+(\\d{1,2})(?:[:.](\\d{2}))?\\b").find(t)?.let { m ->
            val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toIntOrNull() ?: 0
            if (h in 0..23 && mi in 0..59) LocalTime.of(h, mi) else null
        }
        val deadline = Regex("\\b(scadenza|scade|entro)\\b").containsMatchIn(t)
        if (date == null && time == null && !deadline) return null
        return Parsed(date, time, deadline)
    }

    /** titolo senza le parole di data e ora */
    fun clean(s: String): String = s
        .replace(Regex("(?i)\\b(dopodomani|domani|oggi)\\b"), "")
        .replace(Regex("(?i)\\balle?\\s+\\d{1,2}([:.]\\d{2})?\\b"), "")
        .replace(Regex("(?i)\\b(il|l')\\s*\\d{1,2}(\\s+(" + months.joinToString("|") + ")|/\\d{1,2})?\\b"), "")
        .replace(Regex("(?i)\\b(" + days.joinToString("|") { it.dropLast(1) + "[ìi]?" } + ")\\b"), "")
        .replace(Regex("#\\S+"), "")
        .replace(Regex("\\s{2,}"), " ").trim()
}

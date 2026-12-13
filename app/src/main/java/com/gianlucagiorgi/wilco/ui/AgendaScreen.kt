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
import com.gianlucagiorgi.wilco.data.Undo
import com.gianlucagiorgi.wilco.data.MeetingLinks
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Share
import com.gianlucagiorgi.wilco.data.Feedback
import com.gianlucagiorgi.wilco.data.Features
import com.gianlucagiorgi.wilco.data.Move
import com.gianlucagiorgi.wilco.data.Priorities
import com.gianlucagiorgi.wilco.data.Slips
import com.gianlucagiorgi.wilco.data.ContactAction
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Replay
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

/** Viste a scelta, come su iPhone: Oggi, 3 giorni, Settimana, Mese. */
enum class AgendaView(val label: String, val days: Int) { TODAY("Oggi", 1), THREE("3 gg", 3), WEEK("Sett.", 7), NEXT7("7 gg", 7), MONTH("Mese", 1) }

@Composable
fun AgendaScreen() {
    val ctx = LocalContext.current
    val v = storeVersion()
    val undoCount by Undo.count.collectAsState()
    var view by remember { mutableStateOf(runCatching { AgendaView.valueOf(Store.str("agenda.view", "WEEK")) }.getOrDefault(AgendaView.WEEK)) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var day by remember { mutableStateOf(LocalDate.now()) }
    var adding by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var showDone by remember { mutableStateOf<LocalDate?>(null) }
    var open by remember { mutableStateOf<AgendaItem?>(null) }

    val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val last = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    val monthItems = remember(v, month, view) { if (view == AgendaView.MONTH) Agenda.items(ctx, first, last) else emptyList() }
    val busyDays = remember(monthItems) { monthItems.map { it.day }.toSet() }
    // giorni mostrati: in Settimana da lunedì, nelle altre viste dal giorno scelto
    val start = if (view == AgendaView.WEEK) day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else day
    val shown = (0 until view.days).map { start.plusDays(it.toLong()) }
    val rangeItems = remember(v, start, view) { Agenda.items(ctx, start, shown.last()) }
    val backlog = remember(v) { Agenda.backlog(ctx) }
    val deadlines = remember(v) { Store.tasks.value.filter { it.deadline && !it.done && it.due != null }.sortedBy { it.due } }
    LaunchedEffect(v) { AgendaWidget.refresh(ctx) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((if (view == AgendaView.MONTH) month.atDay(1) else day).format(Fmt.monthYear).uppercase().replace(".", ""),
                        fontSize = 40.sp, fontWeight = FontWeight.Light,
                        modifier = Modifier.clickable { month = YearMonth.now(); day = LocalDate.now() })
                    Spacer(Modifier.weight(1f))
                    if (undoCount > 0) IconButton({ Undo.undo(ctx) }) { Icon(Icons.AutoMirrored.Filled.Undo, "Annulla", tint = Accent) }
                    IconButton({ searching = true }) { Icon(Icons.Default.Search, "Cerca", tint = Color.White) }
                    IconButton({ Nav.sheet.value = Sheet.SETTINGS }) { Icon(Icons.Default.Settings, "Impostazioni", tint = Color.White) }
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    AgendaView.entries.forEachIndexed { i, x ->
                        SegmentedButton(view == x, { view = x; Store.setStr("agenda.view", x.name) },
                            SegmentedButtonDefaults.itemShape(i, AgendaView.entries.size), icon = {}) { Text(x.label, fontSize = 12.sp, maxLines = 1) }
                    }
                }
            }
            if (backlog.isNotEmpty()) item { BacklogCard(backlog) { open = it } }
            if (view == AgendaView.MONTH) {
                item { MonthGrid(month, day, busyDays, onDay = { day = it }, onSwipe = { month = month.plusMonths(it.toLong()) }) }
                item { DayCard(day, Agenda.items(ctx, day, day), onOpen = { open = it }, onDone = { showDone = day }) }
            } else {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("‹ prima", color = Dim, modifier = Modifier.clickable { day = day.minusDays(view.days.toLong()) }.padding(8.dp))
                        Text("oggi", color = Accent, modifier = Modifier.clickable { day = LocalDate.now() }.padding(8.dp))
                        Text("dopo ›", color = Dim, modifier = Modifier.clickable { day = day.plusDays(view.days.toLong()) }.padding(8.dp))
                    }
                }
                shown.forEach { d ->
                    item(key = d.toString()) {
                        DayCard(d, rangeItems.filter { it.day == d }, onOpen = { open = it }, onDone = { showDone = d }, Modifier.padding(bottom = 10.dp))
                    }
                }
            }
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
    showDone?.let { DoneSheet(it) { showDone = null } }
    open?.let { ItemSheet(it) { open = null } }
}

/** DA SPUNTARE: i giorni passati non spuntati restano finché non li spunti o li sposti. */
@Composable
private fun BacklogCard(items: List<AgendaItem>, onOpen: (AgendaItem) -> Unit) {
    val ctx = LocalContext.current
    var expanded by remember { mutableStateOf(items.size <= 4) }
    CardBox(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { expanded = !expanded }) {
            Text("DA SPUNTARE", color = Accent, fontWeight = FontWeight.Black, fontSize = 14.sp, letterSpacing = 1.sp)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.clip(CircleShape).background(Accent).padding(horizontal = 7.dp, vertical = 1.dp)) {
                Text("${items.size}", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = Accent)
        }
        if (expanded) items.forEach { it ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(it) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CheckBox(Color(it.color), false, it.kind == AgendaItem.Kind.TASK) { Agenda.toggle(it) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(it.displayTitle, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Fmt.relDay(it.day) + (if (it.hasTime && !it.allDay) " · " + it.start.format(Fmt.time) else ""), color = Accent, fontSize = 13.sp)
                }
                Pill("Oggi", Icons.Default.WbSunny, Accent) { Agenda.reschedule(ctx, it, LocalDate.now()) }
            }
        }
        if (items.size > 1) {
            Spacer(Modifier.height(8.dp))
            Text("Sposta tutti (${items.size})", color = Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                fun all(d: LocalDate) {
                    var n = 0; items.forEach { if (Agenda.reschedule(ctx, it, d, quiet = true)) n++ }
                    Feedback.ok((if (n == 1) "Spostato " else "Spostati $n ") + Move.label(d))
                }
                Pill("Oggi", Icons.Default.Replay, Accent, Modifier.weight(1f)) { all(Move.today) }
                Pill("Domani", Icons.Default.WbSunny, Accent, Modifier.weight(1f)) { all(Move.tomorrow) }
                Pill("Lunedì", Icons.Default.CalendarMonth, Color(0xFF0A84FF), Modifier.weight(1f)) { all(Move.monday) }
                Pill("Altra data", Icons.Default.Event, Color(0xFFBF5AF2), Modifier.weight(1f)) { pickDate(ctx, LocalDate.now().plusDays(2)) { all(it) } }
            }
        }
    }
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
private fun DayCard(day: LocalDate, items: List<AgendaItem>, onOpen: (AgendaItem) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val now = LocalDateTime.now()
    val done = items.count { it.done }
    val meetings = items.count { it.isMeeting }
    val vtc = items.count { it.isMeeting && it.isVideoCall }
    val prio = Priorities.of(day).mapNotNull { id -> items.firstOrNull { it.id == id } }
    CardBox(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Fmt.relDay(day), fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                color = if (day == LocalDate.now()) Accent else Color.White)
            if (items.isNotEmpty()) Text("$done/${items.size} fatti", color = Accent, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                modifier = Modifier.clickable(onClick = onDone).padding(4.dp))
        }
        if (day != LocalDate.now() && day.year == LocalDate.now().year && kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), day)) > 1)
            Text(Fmt.cap(day.format(Fmt.dayLong)), color = Dim, fontSize = 13.sp)
        if (items.isNotEmpty()) {
            LinearProgressIndicator(
                progress = { done.toFloat() / items.size }, color = Accent, trackColor = Card2,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
            )
            if (Features.FUEL.on) FuelGauge(items.filter { !it.done }, day)
        }
        if (day == LocalDate.now()) {
            val waiting = Store.tasks.value.filter { it.person != null && !it.done }
            if (waiting.isNotEmpty()) {
                val people = waiting.mapNotNull { it.person?.lowercase() }.distinct().size
                Text("Da ricevere: ${waiting.size} da $people person${if (people == 1) "a" else "e"}", color = Dim, fontSize = 14.sp,
                    modifier = Modifier.clickable { Nav.tab.value = 2 }.padding(top = 4.dp))
            }
        }
        if (prio.isNotEmpty()) {
            Text("★ PRIORITÀ", color = Accent, fontWeight = FontWeight.Black, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            prio.forEach { ItemRow(it, onOpen) }
            HorizontalDivider(color = Card2)
        }
        if (items.isEmpty()) Text("Niente in agenda. Tocca + per aggiungere.", color = Dim, modifier = Modifier.padding(vertical = 12.dp))
        var lineDrawn = day != LocalDate.now()
        Spacer(Modifier.height(6.dp))
        items.filter { it !in prio }.forEach { it ->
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
                if (Priorities.has(it)) Text("★ ", color = Accent, fontSize = 14.sp)
                Text(if (it.hasTime && !it.allDay) it.start.format(Fmt.time) + "–" + it.end.format(Fmt.time) else "All day", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                it.location?.takeIf { l -> l.isNotBlank() }?.let { l -> Text("  " + l, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
                Spacer(Modifier.weight(1f))
                Text(it.calendar, color = Dim, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

/** Dettagli: Fatto, Oggi · Domani · Lunedì · Altra data, priorità, check-list, luogo, contatti. */
@Composable
fun ItemSheet(ai: AgendaItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    storeVersion()
    val task = ai.taskId?.let { Store.task(it) }
    val person = task?.person ?: ContactAction.person(ai.title)
    var sharing by remember { mutableStateOf(false) }
    if (sharing) ShareSheet(ai) { sharing = false }
    FullSheet("Dettagli", onClose, "Fine") {
        item {
            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CheckBox(Color(ai.color), ai.done, ai.kind == AgendaItem.Kind.TASK) { Agenda.toggle(ai); onClose() }
                    Spacer(Modifier.width(12.dp))
                    Text(ai.displayTitle, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    val star = Priorities.has(ai)
                    Text(if (star) "★" else "☆", color = Accent, fontSize = 28.sp, modifier = Modifier.clickable {
                        if (Priorities.toggle(ai)) Feedback.ok(if (star) "Tolta dalle priorità" else "Priorità del giorno")
                        else Feedback.red("Hai già 3 priorità per questo giorno")
                    }.padding(6.dp))
                }
                Spacer(Modifier.height(10.dp))
                Text(Fmt.cap(ai.start.format(DateTimeFormatter.ofPattern("EEE d MMM", Fmt.it))) +
                    if (ai.hasTime && !ai.allDay) " · " + ai.start.format(Fmt.time) + "–" + ai.end.format(Fmt.time) else " · tutto il giorno",
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(ai.calendar, color = Dim)
                ai.location?.takeIf { it.isNotBlank() }?.let { loc ->
                    Row(Modifier.fillMaxWidth().clickable {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(loc)))) }
                            .onFailure { Feedback.red("Nessuna app di mappe") }
                    }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Place, null, tint = Accent, modifier = Modifier.size(18.dp))
                        Text("  $loc", color = Accent, modifier = Modifier.weight(1f))
                        Text("Naviga", color = Accent, fontWeight = FontWeight.Bold)
                    }
                }
                task?.notes?.let { Text(it, color = Dim, modifier = Modifier.padding(top = 6.dp)) }
                val slips = Slips.count(ai)
                if (slips >= 3) Text("Rimandato $slips volte", color = NowRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            }
            ai.meetingLink?.let { u ->
                Spacer(Modifier.height(10.dp))
                Pill("Entra · " + MeetingLinks.label(u), Icons.Default.Videocam, Color(0xFF0A84FF), Modifier.fillMaxWidth()) {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u))) }
                }
            }
            Spacer(Modifier.height(14.dp))
            Pill(if (ai.done) "Rimetti da fare" else "Fatto", Icons.Default.Check, if (ai.done) NowRed else Ok, Modifier.fillMaxWidth()) { Agenda.toggle(ai); onClose() }
            Spacer(Modifier.height(8.dp))
            MoveRow(ai, onDone = onClose)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ai.eventId != null) Pill("Apri nel calendario", Icons.Default.CalendarMonth, Dim) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ai.eventId)))
                }
                Pill("Elimina", Icons.Default.Delete, NowRed) {
                    if (ai.taskId != null) Store.remove(ai.taskId) else ai.eventId?.let { Agenda.deleteEvent(ctx, it) }
                    Feedback.ok("Eliminato")
                    onClose()
                }
            }
            Spacer(Modifier.height(8.dp))
            Pill("Condividi", Icons.Default.Share, Accent, Modifier.fillMaxWidth()) { sharing = true }
            if (person != null) { Spacer(Modifier.height(8.dp)); ContactCard(person, ai.title) }
            if (Features.CHECKLISTS.on) { Spacer(Modifier.height(8.dp)); ChecklistCard(ai) }
            Spacer(Modifier.height(40.dp))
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
    var link by remember { mutableStateOf("") }
    LaunchedEffect(text) {
        QuickParse.parse(text)?.let { p -> p.date?.let { date = it }; p.time?.let { time = it }; if (p.deadline) deadline = true }
    }
    FullSheet("Nuovo impegno", onClose, "Annulla") {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Field(text, { text = it }, "Dentista domani alle 15") }
                Spacer(Modifier.width(8.dp))
                MicButton { text = it }
            }
            Caption("Scrivi o detta come parli: WILCO capisce giorno e ora. Oppure sistema qui sotto.")
            CardBox {
                ValueRow("Quando", Fmt.cap(date.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Fmt.it)))) { pickDate(ctx, date) { date = it } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Con orario", fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Switch(time != null, { on -> time = if (on) LocalTime.of(9, 0) else null }, colors = SwitchDefaults.colors(checkedTrackColor = Ok))
                }
                time?.let { t -> ValueRow("Alle", t.format(Fmt.time)) { pickTime(ctx, t) { time = it } } }
                if (time != null && cal != -1L && !deadline) {
                    Text("Link riunione", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        MeetingLinks.saved.forEach { (k, u) -> Pill(k, Icons.Default.Videocam, if (link == u) Ok else Accent) { link = if (link == u) "" else u } }
                    }
                    Field(link, { link = it }, if (MeetingLinks.saved.isEmpty()) "Incolla il link (Zoom, Meet, Teams)" else "Oppure incolla un link")
                }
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
                else Agenda.addEvent(ctx, cal, title, date, time, link = link.trim().ifEmpty { null })
                Feedback.ok("Aggiunto " + Fmt.relDay(date).lowercase())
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

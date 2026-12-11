package com.gianlucagiorgi.wilco.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gianlucagiorgi.wilco.Nav
import com.gianlucagiorgi.wilco.Sheet
import com.gianlucagiorgi.wilco.ai.WilcoAI
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.AgendaItem
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.Insights
import com.gianlucagiorgi.wilco.data.LocalTask
import com.gianlucagiorgi.wilco.data.Settings
import com.gianlucagiorgi.wilco.data.Store
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

// MARK: Assistente

@Composable
fun AssistantScreen() {
    val ctx = LocalContext.current
    val v = storeVersion()
    var q by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val items = remember(v) { Agenda.items(ctx, LocalDate.now(), LocalDate.now().plusDays(13)) }
    val insights = remember(v) { Insights.compute(items) }

    fun ask(text: String) {
        if (!Settings.aiConsent) { q = text; consent = true; return }
        busy = true; answer = null
        scope.launch {
            answer = when (val r = WilcoAI.ask(text, items)) { is WilcoAI.Result.Ok -> r.text; is WilcoAI.Result.Err -> r.msg }
            busy = false
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item { Text("Assistente AI", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp)) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Field(q, { q = it }, "Chiedi qualcosa alla tua agenda") }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Accent).clickable(enabled = q.isNotBlank() && !busy) { ask(q) },
                    contentAlignment = Alignment.Center) { Icon(Icons.Default.AutoAwesome, "Chiedi", tint = Color.Black) }
            }
            Caption("Risponde Claude, incluso in WILCO Pro.")
        }
        if (busy) item { Row(Modifier.padding(16.dp)) { CircularProgressIndicator(color = Accent, modifier = Modifier.size(22.dp)); Text("  Sto guardando la tua agenda…", color = Dim) } }
        answer?.let { a ->
            item {
                SectionHeader("Risposta", Icons.Default.AutoAwesome)
                CardBox {
                    AnswerView(a)
                    HorizontalDivider(color = Card2, modifier = Modifier.padding(vertical = 10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Risponde Claude", color = Dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton({ ask(q) }) { Icon(Icons.Default.Refresh, null, tint = Accent); Text(" Chiedi di nuovo", color = Accent) }
                    }
                }
            }
        }
        item {
            Text("I tuoi brief", color = Dim, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BriefTile("Briefing", "Cosa ti aspetta oggi e domani", Icons.Default.WbSunny, listOf(Color(0xFFF2B36F), Color(0xFFF0954A)), Modifier.weight(1f)) { Nav.sheet.value = Sheet.BRIEFING }
                BriefTile("Debriefing", "Recap della sera: cosa è rimasto", Icons.Default.DarkMode, listOf(Color(0xFF9AA5F7), Color(0xFF6E78F0)), Modifier.weight(1f)) { Nav.sheet.value = Sheet.DEBRIEF }
            }
        }
        item {
            Text("Azioni rapide", color = Dim, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            CardBox {
                listOf("Organizza la mia settimana", "Cosa posso rimandare?", "Quante riunioni ho la prossima settimana?").forEach { p ->
                    Text(p, color = Accent, fontSize = 17.sp, modifier = Modifier.fillMaxWidth().clickable { q = p; ask(p) }.padding(vertical = 10.dp))
                }
            }
        }
        if (insights.isNotEmpty()) item {
            Text("Da tenere d'occhio", color = Dim, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            CardBox {
                insights.forEachIndexed { i, ins ->
                    if (i > 0) HorizontalDivider(color = Card2)
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, null, tint = NowRed, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Fmt.relDay(ins.day) + " · " + ins.items[1].start.format(Fmt.time), color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(ins.items[0].title + "  ↔  " + ins.items[1].title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton({ Insights.hide(ins.key) }) { Text("Nascondi", color = Dim, fontSize = 13.sp) }
                    }
                }
            }
            Caption("Calcolati sul telefono, senza AI.")
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
    if (consent) ConsentSheet(onClose = { consent = false }) { Settings.aiConsent = true; consent = false; ask(q) }
}

@Composable
private fun BriefTile(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.height(150.dp).clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(colors)).clickable(onClick = onClick).padding(18.dp)) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(30.dp))
        Spacer(Modifier.weight(1f))
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Text(sub, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
    }
}

@Composable
fun ConsentSheet(onClose: () -> Unit, onOk: () -> Unit) {
    FullSheet("Invio all'AI", onClose, "Annulla") {
        item {
            CardBox {
                Text("Per rispondere, WILCO manda a Claude (Anthropic) solo la tua domanda e titoli, giorni, orari e nomi dei calendari delle prossime due settimane. Mai note, allegati o invitati. Niente viene salvato.", fontSize = 16.sp)
                Spacer(Modifier.height(10.dp))
                Text("Puoi revocare il consenso in Impostazioni → Privacy.", color = Dim)
            }
            Spacer(Modifier.height(16.dp))
            BigButton("Va bene, continua", Icons.Default.Check, onClick = onOk)
        }
    }
}

/** Ricerca negli impegni; se scrivi una domanda risponde l'Assistente. */
@Composable
fun SearchSheet(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<AgendaItem?>(null) }
    val all = remember { Agenda.items(ctx, LocalDate.now().minusDays(60), LocalDate.now().plusDays(180)) }
    val hits = remember(q) { if (q.length < 2) emptyList() else all.filter { it.title.contains(q, true) || it.calendar.contains(q, true) }.take(60) }
    LaunchedEffect(q) {
        answer = null
        if (WilcoAI.isQuestion(q) && Settings.aiConsent) {
            delay(1300); busy = true
            answer = when (val r = WilcoAI.ask(q, all.filter { !it.day.isBefore(LocalDate.now()) && it.day.isBefore(LocalDate.now().plusDays(14)) })) {
                is WilcoAI.Result.Ok -> r.text; is WilcoAI.Result.Err -> r.msg
            }
            busy = false
        }
    }
    FullSheet("Cerca", onClose) {
        item { Field(q, { q = it }, "Cerca o chiedi qualcosa") }
        if (busy) item { Text("Sto guardando la tua agenda…", color = Dim, modifier = Modifier.padding(12.dp)) }
        answer?.let { a -> item { SectionHeader("Risposta", Icons.Default.AutoAwesome); CardBox { AnswerView(a) } } }
        if (hits.isNotEmpty()) item {
            SectionHeader("Trovati", Icons.Default.Search, hits.size)
            CardBox { hits.forEach { h -> ItemRow(h) { open = it } } }
        }
    }
    open?.let { ItemSheet(it) { open = null } }
}

// MARK: Briefing

@Composable
fun BriefingScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val v = storeVersion()
    val evening = LocalTime.now().hour >= Settings.tomorrowFrom
    var tomorrow by remember { mutableStateOf(evening) }
    val day = if (tomorrow) LocalDate.now().plusDays(1) else LocalDate.now()
    val items = remember(v, day) { Agenda.items(ctx, day, day) }
    val timed = items.filter { it.hasTime && !it.allDay }
    val meetings = items.count { it.isMeeting }
    val vtc = items.count { it.isMeeting && it.isVideoCall }
    val deadlines = Store.tasks.value.filter { it.deadline && !it.done && it.due == day }.size + items.count { it.isDeadline }
    val conflicts = remember(items) { Insights.compute(items) }
    val waiting = Store.tasks.value.filter { it.person != null && !it.done && (it.due ?: LocalDate.MAX) <= day }

    FullSheet("Briefing", onClose) {
        item {
            CardBox {
                Text(if (tomorrow) "BRIEFING di DOMANI" else "BRIEFING di OGGI", fontSize = 30.sp, fontWeight = FontWeight.Black)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    SegmentedButton(!tomorrow, { tomorrow = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Oggi") }
                    SegmentedButton(tomorrow, { tomorrow = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Domani") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.cap(day.format(Fmt.dayShort)) + " " + day.year, color = Dim, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (conflicts.isNotEmpty()) Pill("${conflicts.size} da sistemare", Icons.Default.Warning, NowRed) {}
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("${items.size - meetings}", "task", Accent, Modifier.weight(1f))
                    Tile("$meetings", if (vtc > 0) "riunioni ($vtc vtc)" else "riunioni", Color(0xFF0A84FF), Modifier.weight(1f))
                    Tile("$deadlines", "scadenze", NowRed, Modifier.weight(1f))
                }
                if (timed.isNotEmpty()) {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WbSunny, null, tint = Accent); Text("  " + timed.first().start.format(Fmt.time), color = Accent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(4.dp).clip(RoundedCornerShape(2.dp))
                            .background(Brush.horizontalGradient(listOf(Accent, Color(0xFF6E78F0)))))
                        Icon(Icons.Default.DarkMode, null, tint = Color(0xFF6E78F0)); Text("  " + timed.maxOf { it.end }.format(Fmt.time), color = Color(0xFF6E78F0), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                }
            }
        }
        if (conflicts.isNotEmpty()) item {
            SectionHeader("Attenzione", Icons.Default.Warning, conflicts.size, NowRed)
            CardBox { conflicts.forEach { c -> Text(c.items[1].start.format(Fmt.time) + "  " + c.items[0].displayTitle + " ↔ " + c.items[1].displayTitle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 4.dp)) } }
        }
        if (waiting.isNotEmpty()) item {
            SectionHeader("Chi sollecitare", Icons.Default.Person, waiting.size)
            CardBox { waiting.forEach { t -> Text("${t.person}: ${t.title}", modifier = Modifier.padding(vertical = 4.dp)) } }
        }
        item {
            SectionHeader("La giornata", Icons.Default.CalendarMonth)
            CardBox { if (items.isEmpty()) Text("Giornata libera.", color = Dim) else items.forEach { ItemRow(it) {} } }
        }
        item {
            Spacer(Modifier.height(16.dp))
            BigButton("WILCO — si parte") { onClose() }
            Spacer(Modifier.height(10.dp))
            RitualTimes(debrief = false)
            Spacer(Modifier.height(40.dp))
        }
    }
}

// MARK: Debriefing

@Composable
fun DebriefScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val v = storeVersion()
    val today = LocalDate.now()
    val sunday = today.dayOfWeek == DayOfWeek.SUNDAY
    val from = if (sunday) today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else today
    val items = remember(v) { Agenda.items(ctx, from, today) }
    val ignoredKey = "debrief.ignored.$today"
    val ignored = remember { mutableStateListOf<String>().apply { addAll(Store.prefs.getStringSet(ignoredKey, emptySet())!!) } }
    val handled = remember { mutableStateListOf<Pair<String, String>>() }
    val open = items.filter { !it.done && !(it.kind == AgendaItem.Kind.EVENT && it.allDay) && it.id !in ignored } +
        Agenda.overdue().filter { "task:${it.id}" !in ignored }.map { t -> Agenda.items(ctx, t.due!!, t.due!!).firstOrNull { it.taskId == t.id } }.filterNotNull()
    val done = items.count { it.done }
    val meetings = items.filter { it.isMeeting }
    val reminders = items.filter { it.kind == AgendaItem.Kind.TASK }
    val pct = if (items.isEmpty()) 100 else done * 100 / items.size
    var verdict by remember { mutableStateOf("") }
    var byAI by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var delegating by remember { mutableStateOf<AgendaItem?>(null) }
    val nextMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))

    LaunchedEffect(Unit) {
        val numbers = "Fatti $done su ${items.size} ($pct%). Riunioni ${meetings.count { it.done }}/${meetings.size}. Promemoria ${reminders.count { it.done }}/${reminders.size}. Rimasti ${open.size}."
        verdict = if (open.isEmpty()) "Giornata chiusa: $done su ${items.size}. Domani si riparte puliti." else "Chiuso il $pct% del piano: ${open.size} cose non fatte."
        if (Settings.aiConsent) (WilcoAI.verdict(numbers) as? WilcoAI.Result.Ok)?.let { verdict = it.text; byAI = true }
    }

    FullSheet("Debriefing", onClose) {
        item {
            CardBox {
                Text(if (sunday) "DEBRIEFING della SETTIMANA" else "DEBRIEFING di OGGI", fontSize = 28.sp, fontWeight = FontWeight.Black)
                Text(Fmt.cap(today.format(Fmt.dayShort)) + " " + today.year, color = Dim, fontSize = 18.sp)
                HorizontalDivider(color = Card2, modifier = Modifier.padding(vertical = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("$done/${items.size}", "fatti", if (pct >= 80) Ok else if (pct >= 50) Accent else NowRed, Modifier.weight(1f))
                    Tile("$pct%", "efficienza", if (pct >= 75) Ok else if (pct >= 50) Accent else NowRed, Modifier.weight(1f))
                    Tile("${open.size}", "rimasti", if (open.isEmpty()) Ok else Accent, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("${meetings.count { it.done }}/${meetings.size}", "riunioni", Color(0xFF0A84FF), Modifier.weight(1f))
                    Tile("${reminders.count { it.done }}/${reminders.size}", "promemoria", Accent, Modifier.weight(1f))
                }
            }
        }
        if (open.isNotEmpty()) item {
            Row(Modifier.padding(vertical = 14.dp)) {
                Text(if (open.size == 1) "🏁  Ti manca 1 cosa per chiudere la giornata" else "🏁  Ti mancano ${open.size} cose per chiudere la giornata",
                    color = Accent, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            }
            CardBox {
                open.forEach { it ->
                    val h = handled.firstOrNull { p -> p.first == it.id }?.second
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(it.displayTitle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(h ?: if (it.hasTime && !it.allDay) it.start.format(Fmt.time) else "", color = if (h != null) Ok else Dim, fontSize = 13.sp)
                    }
                    if (h == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        Pill("Fatto", Icons.Default.Check, Ok, Modifier.weight(1f)) { Agenda.toggle(it); handled += it.id to "Fatto" }
                        Pill("Domani", Icons.Default.WbSunny, Accent, Modifier.weight(1f)) { Agenda.reschedule(ctx, it, today.plusDays(1)); handled += it.id to "Domani" }
                        Pill("Lunedì", Icons.Default.CalendarMonth, Color(0xFF0A84FF), Modifier.weight(1f)) { Agenda.reschedule(ctx, it, nextMonday); handled += it.id to "Lunedì" }
                        Pill("Delega", Icons.Default.Person, Color(0xFFBF5AF2), Modifier.weight(1f)) { delegating = it }
                    }
                    Text("Ignora solo oggi", color = Dim, fontSize = 12.sp, modifier = Modifier.clickable {
                        ignored += it.id; Store.prefs.edit().putStringSet(ignoredKey, ignored.toSet()).apply()
                    }.padding(bottom = 6.dp))
                    HorizontalDivider(color = Card2)
                }
                if (open.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    Pill("Sposta tutto a domani", Icons.Default.WbSunny, Accent, Modifier.fillMaxWidth()) {
                        open.filter { o -> handled.none { it.first == o.id } }.forEach { Agenda.reschedule(ctx, it, today.plusDays(1)); handled += it.id to "Domani" }
                    }
                }
            }
        }
        item {
            Text("Il verdetto di WILCO", color = Dim, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            CardBox {
                Row { Icon(Icons.Default.Headphones, null, tint = Accent); Spacer(Modifier.width(12.dp)); Text(verdict.ifEmpty { "…" }, fontSize = 16.sp) }
            }
            Caption(if (byAI) "Scritto dall'AI con i soli numeri qui sopra." else "Calcolato dai numeri, senza giri di parole.")
            Spacer(Modifier.height(14.dp))
            BigButton(if (sunday) "FAI IL BRIEFING DELLA SETTIMANA" else "FAI IL BRIEFING PER DOMANI", Icons.Default.WbSunny) { Nav.sheet.value = Sheet.BRIEFING }
            TextButton(onClose, Modifier.fillMaxWidth()) { Text("Chiudi la giornata", color = Color.White, fontWeight = FontWeight.SemiBold) }
            RitualTimes(debrief = true)
            Spacer(Modifier.height(40.dp))
        }
    }
    delegating?.let { it ->
        DelegateSheet(it.displayTitle, onClose = { delegating = null }) { name ->
            Store.upsert(LocalTask(title = it.title, person = name, due = today.plusDays(3), followUp = today.plusDays(2)))
            Agenda.toggle(it); handled += it.id to "Affidata a $name"; delegating = null
        }
    }
}

@Composable
fun DelegateSheet(title: String, onClose: () -> Unit, onPick: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    val known = remember { (com.gianlucagiorgi.wilco.link.WilcoLink.pairs.map { it.name } + com.gianlucagiorgi.wilco.link.WilcoLink.onWilco.map { it.name }).filter { it.isNotBlank() }.distinct() }
    FullSheet("Delega", onClose, "Annulla") {
        item {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(vertical = 8.dp))
            Field(name, { name = it }, "A chi? Scrivi il nome")
            if (known.isNotEmpty()) {
                Text("GIÀ SU WILCO", color = Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                CardBox { known.filter { name.isBlank() || it.contains(name, true) }.forEach { n -> Text(n, modifier = Modifier.fillMaxWidth().clickable { onPick(n) }.padding(vertical = 10.dp)) } }
            }
            Spacer(Modifier.height(14.dp))
            BigButton("Affida", Icons.Default.Person, enabled = name.isNotBlank()) { onPick(name.trim()) }
        }
    }
}

/** "Quando arriva il briefing/debriefing": interruttore e orario. */
@Composable
fun RitualTimes(debrief: Boolean) {
    val ctx = LocalContext.current
    storeVersion()
    val on = if (debrief) Settings.debriefOn else Settings.briefingOn
    val min = if (debrief) Settings.debriefMin else Settings.briefingMin
    Text(if (debrief) "Quando arriva il debriefing" else "Quando arriva il briefing", color = Dim, fontWeight = FontWeight.Bold, fontSize = 18.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (debrief) "Avvisami ogni sera" else "Avvisami ogni mattina", fontSize = 16.sp, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(on, {
                if (debrief) Settings.debriefOn = it else Settings.briefingOn = it
                com.gianlucagiorgi.wilco.notify.Notifier.scheduleAll(ctx)
            })
        }
        ValueRow("Alle", "%02d:%02d".format(min / 60, min % 60)) {
            pickTime(ctx, LocalTime.of(min / 60, min % 60)) { t ->
                if (debrief) Settings.debriefMin = t.hour * 60 + t.minute else Settings.briefingMin = t.hour * 60 + t.minute
                com.gianlucagiorgi.wilco.notify.Notifier.scheduleAll(ctx)
            }
        }
        if (!debrief) ValueRow("Mostra domani dalle", "%02d:00".format(Settings.tomorrowFrom)) {
            pickTime(ctx, LocalTime.of(Settings.tomorrowFrom, 0)) { Settings.tomorrowFrom = it.hour }
        }
    }
    Caption("Una notifica con la giornata; toccandola si apre questa pagina.")
}

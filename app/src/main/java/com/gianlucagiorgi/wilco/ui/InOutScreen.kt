package com.gianlucagiorgi.wilco.ui

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.AgendaItem
import com.gianlucagiorgi.wilco.data.Feedback
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.LocalTask
import com.gianlucagiorgi.wilco.data.Settings
import com.gianlucagiorgi.wilco.data.Slips
import com.gianlucagiorgi.wilco.data.Store
import com.gianlucagiorgi.wilco.link.Attachments
import com.gianlucagiorgi.wilco.link.WilcoLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dFmt = DateTimeFormatter.ofPattern("EEE d MMM", Fmt.it)
private fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
private fun ldt(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()
private fun whenText(ms: Long, allDay: Boolean) = ldt(ms).let { Fmt.cap(it.toLocalDate().format(dFmt)) + if (allDay) "" else " · " + it.toLocalTime().format(Fmt.time) }
private fun taskWhen(t: LocalTask) = (t.due?.let { Fmt.cap(it.format(dFmt)) } ?: "—") + (t.time?.let { " · " + it.format(Fmt.time) } ?: "")

/** Trova un impegno dell'agenda dalla sua origine ("task:<id>" o "ev:<id>") vicino a un giorno. */
fun findBySource(ctx: Context, source: String, around: LocalDate): AgendaItem? =
    Agenda.items(ctx, around.minusDays(1), around.plusDays(1)).firstOrNull { Slips.base(it) == source }
        ?: Agenda.items(ctx, LocalDate.now().minusDays(30), LocalDate.now().plusDays(120)).firstOrNull { Slips.base(it) == source }

/** Data e poi ora (se serve), con le finestre di sistema */
private fun pickDateTime(ctx: Context, start: LocalDateTime, withTime: Boolean, onPick: (LocalDateTime) -> Unit) {
    pickDate(ctx, start.toLocalDate()) { d -> if (withTime) pickTime(ctx, start.toLocalTime()) { t -> onPick(d.atTime(t)) } else onPick(d.atStartOfDay()) }
}

/** «Mandi anche la modifica?» dopo aver spostato un impegno che avevi mandato a qualcuno su WILCO */
object ResendAsk {
    data class Req(val source: String, val day: LocalDate, val to: List<String>)
    val req = MutableStateFlow<Req?>(null)
}

@Composable
fun ResendHost() {
    val r by ResendAsk.req.collectAsState()
    val x = r ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { ResendAsk.req.value = null },
        title = { Text("Mandi anche la modifica?") },
        text = { Text("L'avevi mandato a " + x.to.joinToString(", ") + ". Ricevono il nuovo orario su WILCO.") },
        confirmButton = {
            TextButton({
                ResendAsk.req.value = null
                scope.launch {
                    val item = findBySource(ctx, x.source, x.day) ?: run { Feedback.red("Impegno non trovato"); return@launch }
                    var n = 0
                    x.to.forEach { if (WilcoLink.sendEvent(item, it, update = true)) n++ }
                    if (n > 0) Feedback.ok("Modifica mandata a " + x.to.joinToString(", ")) else Feedback.red("Non sono riuscito a mandarla. Riprova.")
                }
            }) { Text("Manda", color = Accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton({ ResendAsk.req.value = null }) { Text("No", color = Dim) } },
        containerColor = Card,
    )
}

/** Finestra con nota facoltativa (WILCO, Accetta, Rifiuta) */
private data class Ask(val title: String, val message: String, val button: String, val red: Boolean, val run: (String) -> Unit)

@Composable
private fun NoteDialog(a: Ask, onClose: () -> Unit) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(a.title) },
        text = { Column { Text(a.message, color = Dim); Spacer(Modifier.height(8.dp)); Field(note, { note = it }, "Nota (facoltativa)", singleLine = false) } },
        confirmButton = { TextButton({ onClose(); a.run(note) }) { Text(a.button, color = if (a.red) NowRed else Accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClose) { Text("Annulla", color = Dim) } },
        containerColor = Card,
    )
}

@Composable
fun InOutScreen() {
    val ctx = LocalContext.current
    val v = storeVersion()
    val tasks by Store.tasks.collectAsState()
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var asking by remember { mutableStateOf(false) }
    var reminding by remember { mutableStateOf<LocalTask?>(null) }
    var history by remember { mutableStateOf(false) }

    val replies = remember(v, tick) { WilcoLink.replies }
    val declinedUnseen = remember(v, tick) { WilcoLink.declinedUnseen }
    val incoming = remember(v, tick) { WilcoLink.events }
    val declinedByMe = remember(v, tick) { WilcoLink.declinedByMe }
    val asked = tasks.filter { WilcoLink.isReceived(it.id) && !it.done && it.id !in declinedByMe }.sortedBy { it.due }
    val waiting = tasks.filter { it.person != null && !it.done }.sortedBy { it.due }
    val now = System.currentTimeMillis()
    val copies = remember(v, tick) { WilcoLink.copies.filter { it.state != "no" && it.start > now - 86_400_000L }.sortedBy { it.start } }
    val log = remember(v, tick, history) { if (history) WilcoLink.log.sortedByDescending { it.at } else emptyList() }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Text("IN & OUT", fontSize = 34.sp, fontWeight = FontWeight.Light, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
        }

        // MARK: Novità: risposte e rifiuti
        if (replies.isNotEmpty() || declinedUnseen.isNotEmpty()) {
            item { SectionHeader("Novità per te", Icons.Default.NotificationsActive, replies.size + declinedUnseen.size) }
            items(replies, key = { "r" + it.id }) { r ->
                val col = when (r.kind) { "ok" -> Ok; "alt" -> Accent; else -> NowRed }
                CardBox(Modifier.padding(bottom = 8.dp)) {
                    Text(r.from + " " + when (r.kind) { "ok" -> "ha accettato"; "alt" -> "propone un altro orario"; else -> "ha rifiutato" },
                        color = col, fontWeight = FontWeight.Bold)
                    Text("«${r.title}»", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 2.dp))
                    r.alt?.let { Text("Propone: " + whenText(it, false), color = Accent) }
                    r.note?.let { Text("💬 $it", color = Dim) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        if (r.kind == "alt" && r.alt != null) {
                            Pill("Accetta l'orario", Icons.Default.Check, Ok) {
                                WilcoLink.replies = WilcoLink.replies.filter { it.id != r.id }; tick++
                                scope.launch { acceptAlt(ctx, r) }
                            }
                            Pill("Tieni il mio", Icons.Default.Close, Dim) {
                                WilcoLink.replies = WilcoLink.replies.filter { it.id != r.id }; tick++
                                scope.launch { keepMine(ctx, r) }
                            }
                        } else Pill("Ok", Icons.Default.Check, Accent) { WilcoLink.replies = WilcoLink.replies.filter { it.id != r.id }; tick++ }
                    }
                }
            }
            items(declinedUnseen.toList(), key = { "d$it" }) { id ->
                val t = Store.task(id)
                CardBox(Modifier.padding(bottom = 8.dp)) {
                    Text("${t?.person ?: "Non può"} ha rifiutato", color = NowRed, fontWeight = FontWeight.Bold)
                    Text("«${t?.title ?: ""}»", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 2.dp))
                    Text("Chiedila a qualcun altro o cambiala.", color = Dim, fontSize = 14.sp)
                    Pill("Ok", Icons.Default.Check, Accent, Modifier.padding(top = 8.dp)) { WilcoLink.declinedUnseen = WilcoLink.declinedUnseen - id; tick++ }
                }
            }
        }

        // MARK: Ti hanno chiesto
        if (asked.isNotEmpty()) {
            item { SectionHeader("Ti hanno chiesto", Icons.Default.Inbox, asked.size) }
            items(asked, key = { "a" + it.id }) { t ->
                val from = WilcoLink.requestedBy(t) ?: "un collega"
                val pend = WilcoLink.isPending(t.id)
                CardBox(Modifier.padding(bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // la casella compare solo dopo il WILCO
                        if (!pend) { CheckBox(Accent, false, true) { Agenda.toggle(itemFor(ctx, t)) }; Spacer(Modifier.width(10.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(t.title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            Text("Da $from · " + kindLabel(t) + " " + taskWhen(t), color = Dim, fontSize = 14.sp)
                        }
                        if (!pend) Text("WILCO ✓", color = Ok, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    if (pend) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Pill("WILCO", Icons.Default.ThumbUp, Accent, Modifier.weight(1f)) {
                            ask = Ask("WILCO a «${t.title}»?", "$from riceve la risposta su WILCO.", "WILCO", false) { n ->
                                if (WilcoLink.acknowledge(t.id, t.due ?: LocalDate.now(), t.time, n)) { Feedback.ok("WILCO mandato a $from"); Feedback.tick() }
                                else Feedback.red("Non sono riuscito a mandarlo. Riprova.")
                                tick++
                            }
                        }
                        Pill("Altra data", Icons.Default.Event, Color(0xFFBF5AF2), Modifier.weight(1f)) {
                            pickDateTime(ctx, (t.due ?: LocalDate.now()).atTime(t.time ?: LocalTime.of(9, 0)), t.time != null) { d ->
                                if (WilcoLink.acknowledge(t.id, d.toLocalDate(), if (t.time != null) d.toLocalTime() else null))
                                    Feedback.ok("WILCO per il " + d.toLocalDate().format(Fmt.dmy) + ": $from lo sa")
                                tick++
                            }
                        }
                        Pill("Rifiuta", Icons.Default.Close, NowRed, Modifier.weight(1f)) {
                            ask = Ask("Rifiutare «${t.title}»?", "$from riceve la risposta su WILCO.", "Rifiuta", true) { n ->
                                if (WilcoLink.decline(t.id, n)) Feedback.ok("Rifiutata: $from lo sa") else Feedback.red("Non sono riuscito a mandarlo. Riprova.")
                                tick++
                            }
                        }
                    }
                    Attachments.list(ctx, t.id).forEach { f ->
                        Text("📎 " + f.name, color = Accent, modifier = Modifier.clickable {
                            val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, ctx.contentResolver.getType(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }.padding(vertical = 3.dp))
                    }
                }
            }
        }

        // MARK: Ricevuti su WILCO (impegni in copia)
        if (incoming.isNotEmpty()) {
            item { SectionHeader("Ricevuti su WILCO", Icons.Default.Inbox, incoming.size) }
            items(incoming, key = { "e" + it.id }) { e ->
                CardBox(Modifier.padding(bottom = 8.dp)) {
                    if (e.update) Text("MODIFICATO", color = Accent, fontWeight = FontWeight.Black, fontSize = 11.sp)
                    Text(e.title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text("Da ${e.from} · " + whenText(e.start, e.allDay) + (e.place?.let { " · $it" } ?: ""), color = Dim, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                        val isUpdate = WilcoLink.inserted.containsKey(e.id) || WilcoLink.got.containsKey(e.id)
                        Pill(if (isUpdate) "Aggiorna" else "Accetta", Icons.Default.Check, Ok, Modifier.weight(1f)) {
                            val run: (String) -> Unit = { n ->
                                val r = WilcoLink.insert(ctx, e)
                                if (r.isEmpty()) Feedback.red("Non sono riuscito a inserirlo nel calendario. Riprova.")
                                else {
                                    Feedback.ok(r); Feedback.tick()
                                    if (!isUpdate) { WilcoLink.addLog("accepted", "Hai accettato: ${e.title}", "da ${e.from}"); scope.launch { WilcoLink.replyEvent(e, true, n) } }
                                }
                                tick++
                            }
                            if (isUpdate) run("") else ask = Ask("Accettare «${e.title}»?", "${e.from} riceve la risposta su WILCO.", "Accetta", false, run)
                        }
                        if (!e.allDay) Pill("Altro orario", Icons.Default.Event, Color(0xFFBF5AF2), Modifier.weight(1f)) {
                            pickDateTime(ctx, ldt(e.start), true) { d ->
                                scope.launch {
                                    if (WilcoLink.replyEvent(e, false, "", d)) Feedback.ok("Proposta mandata a ${e.from}") else Feedback.red("Non sono riuscito a mandarla. Riprova.")
                                    tick++
                                }
                            }
                        }
                        Pill("Rifiuta", Icons.Default.Close, NowRed, Modifier.weight(1f)) {
                            ask = Ask("Rifiutare «${e.title}»?", "${e.from} riceve la risposta su WILCO.", "Rifiuta", true) { n ->
                                WilcoLink.events = WilcoLink.events.filter { it.id != e.id }
                                WilcoLink.myAlt = WilcoLink.myAlt - e.id
                                scope.launch { WilcoLink.replyEvent(e, false, n) }
                                Feedback.ok("Rifiutato: ${e.from} lo sa"); tick++
                            }
                        }
                    }
                }
            }
        }

        // MARK: Hai affidato (impegni mandati in copia)
        if (copies.isNotEmpty()) {
            item { SectionHeader("Condivisi", Icons.Default.Outbox, copies.size) }
            item {
                CardBox {
                    copies.forEachIndexed { i, c ->
                        if (i > 0) HorizontalDivider(color = Card2, modifier = Modifier.padding(vertical = 6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("A ${c.to} · " + whenText(c.start, false), color = Dim, fontSize = 13.sp)
                            }
                            val (txt, col) = when (c.state) { "ok" -> "accettato" to Ok; "alt" -> "altro orario" to Accent; else -> "in attesa" to Color(0xFFFFD60A) }
                            Text(txt, color = col, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // MARK: Aspetti da altri
        item { SectionHeader("Aspetti da altri", Icons.Default.Person, waiting.size.takeIf { it > 0 }) }
        if (waiting.isEmpty()) item { CardBox { Text("Niente in attesa.", color = Dim) } }
        else items(waiting, key = { "w" + it.id }) { t ->
            val late = (t.due ?: LocalDate.MAX).isBefore(LocalDate.now())
            val refused = WilcoLink.declined.containsKey(t.id)
            CardBox(Modifier.padding(bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.person ?: "", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    when {
                        refused -> Text("RIFIUTATA", color = NowRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        WilcoLink.acked.containsKey(t.id) -> Text("WILCO ✓", color = Ok, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        WilcoLink.viaWilco(t.id) -> Text("in attesa", color = Color(0xFFFFD60A), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                Text(t.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp))
                Text(kindLabel(t) + " " + taskWhen(t) + if (late) " · in ritardo" else "", color = if (late) NowRed else Dim, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Pill("Arrivato", Icons.Default.Check, Ok) { Store.upsert(t.copy(done = true, completedAt = System.currentTimeMillis())); Feedback.ok("Arrivato"); Feedback.tick() }
                    if (!refused) Pill("Ricordaglielo", Icons.Default.NotificationsActive, Accent) { reminding = t }
                    if (!WilcoLink.viaWilco(t.id)) Pill("Manda su WILCO", Icons.Default.Send, Color(0xFF0A84FF)) { scope.launch { send(ctx, t) } }
                }
            }
        }

        // MARK: Chiedi a qualcuno
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { SectionHeader("Chiedi a qualcuno", Icons.Default.Send) }
                IconButton({ asking = !asking }) { Icon(if (asking) Icons.Default.Close else Icons.Default.Add, if (asking) "Chiudi" else "Chiedi a qualcuno", tint = Accent) }
            }
        }
        if (asking) item { AskForm { t -> asking = false; scope.launch { send(ctx, t) } } }

        // MARK: Storico
        item {
            Row(Modifier.fillMaxWidth().clickable { history = !history }.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionHeader("Storico", Icons.Default.History, color = Dim) }
                Icon(if (history) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = Dim)
            }
        }
        if (history) {
            if (log.isEmpty()) item { CardBox { Text("Ancora niente.", color = Dim) } }
            items(log, key = { "h" + it.at + it.title.hashCode() }) { e ->
                val col = when (e.kind) { "accepted", "done" -> Ok; "refused" -> NowRed; "sent" -> Color(0xFF0A84FF); else -> Color(0xFFFFD60A) }
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(col))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(e.title, fontWeight = FontWeight.SemiBold)
                        if (e.detail.isNotBlank()) Text(e.detail, color = Dim, fontSize = 13.sp)
                        Text(ldt(e.at).format(DateTimeFormatter.ofPattern("d MMM HH:mm", Fmt.it)), color = Dim, fontSize = 12.sp)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
    ask?.let { NoteDialog(it) { ask = null } }
    reminding?.let { RemindSheet(it) { reminding = null } }
}

private fun kindLabel(t: LocalTask) = when (t.askKind) { "deadline" -> "Scadenza"; "event" -> "Impegno"; else -> "Entro" }

/** l'impegno dell'agenda di una richiesta (per spuntarla con conferma e annulla) */
private fun itemFor(ctx: Context, t: LocalTask): AgendaItem {
    val d = t.due ?: LocalDate.now()
    return Agenda.items(ctx, d, d).firstOrNull { it.taskId == t.id }
        ?: AgendaItem(id = "task:${t.id}", title = t.title, start = d.atStartOfDay(), end = d.atStartOfDay(), allDay = true, hasTime = false,
            calendar = "WILCO", color = 0xFFFF9500.toInt(), kind = AgendaItem.Kind.TASK, done = t.done, taskId = t.id)
}

/** manda una richiesta: su WILCO se c'è, altrimenti con un link da girare */
private suspend fun send(ctx: Context, t: LocalTask) {
    when (val r = WilcoLink.delegate(t)) {
        is WilcoLink.SendResult.Sent -> Feedback.ok("Arrivata a ${t.person} su WILCO")
        is WilcoLink.SendResult.InviteLink -> {
            val msg = "Ciao ${t.person}, ti ho chiesto su WILCO: \"${t.title}\"" + (t.due?.let { " entro il " + it.format(Fmt.dmy) } ?: "") + ".\nAprila qui: ${r.url}"
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), "Manda la richiesta"))
        }
        else -> Feedback.red("Salvata qui. Non sono riuscito a mandarla: riprova.")
    }
}

/** l'altro propone un orario e io lo accetto: sposto il mio impegno e gli mando la modifica */
private suspend fun acceptAlt(ctx: Context, r: WilcoLink.EventReply) {
    val c = WilcoLink.copies.firstOrNull { it.ref == r.ref } ?: run { Feedback.red("Impegno non trovato"); return }
    val alt = ldt(r.alt ?: return)
    val item = findBySource(ctx, c.source, ldt(c.start).toLocalDate()) ?: run { Feedback.red("Impegno non trovato"); return }
    val dur = java.time.Duration.between(item.start, item.end)
    if (item.taskId != null) Store.task(item.taskId)?.let { Store.upsert(it.copy(due = alt.toLocalDate(), time = alt.toLocalTime())) }
    else item.eventId?.let { Agenda.updateEvent(ctx, it, item.title, alt, alt.plus(dur), false, item.location) }
    val moved = findBySource(ctx, c.source, alt.toLocalDate()) ?: item
    if (WilcoLink.sendEvent(moved, r.from, update = true, start = alt, end = alt.plus(dur))) {
        WilcoLink.copies = WilcoLink.copies.map { if (it.ref == r.ref && it.to.equals(r.from, true)) it.copy(state = "ok", start = ms(alt)) else it }
        Feedback.ok("Spostato al " + alt.toLocalDate().format(Fmt.dmy) + " alle " + alt.toLocalTime().format(Fmt.time) + ": ${r.from} lo sa")
    } else Feedback.red("Spostato qui, ma non sono riuscito ad avvisare ${r.from}")
}

/** tengo il mio orario: lo rimando com'è */
private suspend fun keepMine(ctx: Context, r: WilcoLink.EventReply) {
    val c = WilcoLink.copies.firstOrNull { it.ref == r.ref } ?: return
    val item = findBySource(ctx, c.source, ldt(c.start).toLocalDate()) ?: run { Feedback.red("Impegno non trovato"); return }
    if (WilcoLink.sendEvent(item, r.from, update = true)) {
        WilcoLink.copies = WilcoLink.copies.map { if (it.ref == r.ref && it.to.equals(r.from, true)) it.copy(state = "wait") else it }
        Feedback.ok("Tieni il tuo orario: ${r.from} lo sa")
    } else Feedback.red("Non sono riuscito a mandarlo. Riprova.")
}

/** Chiedi a qualcuno: una cosa da fare, una scadenza (con promemoria) o un impegno (con ora e durata) */
@Composable
private fun AskForm(onSend: (LocalTask) -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var person by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var due by remember { mutableStateOf(LocalDate.now().plusDays(3)) }
    var time by remember { mutableStateOf<LocalTime?>(null) }
    var minutes by remember { mutableStateOf(60) }
    var warn by remember { mutableStateOf(listOf(7, 3, 1)) }
    var draft by remember { mutableStateOf("draft-" + System.nanoTime()) }
    var tick by remember { mutableStateOf(0) }
    var myName by remember { mutableStateOf(Settings.myName) }
    val people = remember { WilcoLink.people }

    CardBox {
        if (Settings.myName.isBlank()) {
            Text("Come ti chiami? Lo vede chi riceve le tue richieste.", color = Dim, fontSize = 14.sp)
            Field(myName, { myName = it; Settings.myName = it.trim() }, "Nome e cognome")
            Spacer(Modifier.height(10.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf<Pair<String?, String>>(null to "Da fare", "deadline" to "Scadenza", "event" to "Impegno").forEach { (k, l) ->
                Pill(l, if (kind == k) Icons.Default.Check else null, if (kind == k) Accent else Dim, Modifier.weight(1f)) {
                    kind = k
                    if (k == "event" && time == null) time = LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
                    if (k == null) time = null
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Field(title, { title = it }, when (kind) { "deadline" -> "Cosa scade? (es. relazione)"; "event" -> "Che impegno? (es. riunione budget)"; else -> "Cosa ti deve fare o consegnare?" })
        Spacer(Modifier.height(8.dp))
        Field(person, { person = it }, "A chi? Scrivi il nome")
        val sugg = people.filter { person.length >= 1 && it.contains(person, true) && !it.equals(person, true) }.take(4)
        if (sugg.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            sugg.forEach { p -> Pill("W  $p", null, Accent) { person = p } }
        }
        if (person.isNotBlank() && WilcoLink.isOnWilco(person)) Text("✓ Ha WILCO: arriva direttamente sul suo telefono", color = Ok, fontSize = 13.sp)
        ValueRow(if (kind == "event") "Il" else "Entro il", due.format(Fmt.dmy)) { pickDate(ctx, due) { due = it } }
        if (kind != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (kind == "event") "Alle" else "A un'ora precisa", fontSize = 16.sp, modifier = Modifier.weight(1f))
                if (kind == "deadline") Switch(time != null, { time = if (it) LocalTime.of(12, 0) else null })
            }
            time?.let { tm -> ValueRow("Ora", tm.format(Fmt.time)) { pickTime(ctx, tm) { time = it } } }
        }
        if (kind == "event") Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            listOf(30, 60, 90, 120).forEach { m -> Pill(if (m < 60) "$m'" else "${m / 60}h" + if (m % 60 > 0) "30" else "", null, if (minutes == m) Accent else Dim, Modifier.weight(1f)) { minutes = m } }
        }
        if (kind == "deadline") {
            Text("Avvisalo", fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                listOf(7, 3, 1).forEach { d ->
                    val on = d in warn
                    Pill((if (d == 1) "1 giorno" else "$d giorni") + " prima", if (on) Icons.Default.Check else null, if (on) Accent else Dim, Modifier.weight(1f)) {
                        warn = if (on) warn - d else warn + d
                    }
                }
            }
        }
        Field(notes, { notes = it }, "Note (facoltativo)", singleLine = false)
        key(tick) { AttachBar(draft) { tick++ } }
        Spacer(Modifier.height(10.dp))
        BigButton("Manda", Icons.Default.Send, enabled = title.isNotBlank() && person.isNotBlank() && (kind != "event" || time != null)) {
            val t = LocalTask(title = title.trim(), person = person.trim(), due = due, time = time, notes = notes.trim().ifEmpty { null },
                followUp = LocalDate.now().plusDays(2), askKind = kind, warnDays = warn.sortedDescending(),
                durationMin = if (kind == "event") minutes else null)
            Attachments.move(ctx, draft, t.id)
            Store.upsert(t)
            onSend(t)
        }
    }
}

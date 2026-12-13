package com.gianlucagiorgi.wilco.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.Box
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
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.LocalTask
import com.gianlucagiorgi.wilco.data.Settings
import com.gianlucagiorgi.wilco.data.Store
import com.gianlucagiorgi.wilco.link.Attachments
import com.gianlucagiorgi.wilco.link.WilcoLink
import com.gianlucagiorgi.wilco.notify.Notifier
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Fmt.it)

/** Barra allegati: file e foto dalla galleria (la fotocamera si aggiunge con FileProvider). */
@Composable
fun AttachBar(id: String, onChange: () -> Unit) {
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        uris.forEach { Attachments.addUri(ctx, id, it) }; onChange()
    }
    var shot by remember { mutableStateOf<java.io.File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (!ok) shot?.delete()
        shot = null; onChange()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        Pill("Fotocamera", Icons.Default.PhotoCamera, Accent) {
            val f = Attachments.add(ctx, id, "foto-" + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".jpg", ByteArray(0))
            shot = f
            runCatching { camera.launch(androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)) }
                .onFailure { f.delete(); com.gianlucagiorgi.wilco.data.Feedback.red("Fotocamera non disponibile") }
        }
        Pill("Foto", Icons.Default.AttachFile, Accent) { pick.launch("image/*") }
        Pill("File", Icons.Default.AttachFile, Accent) { pick.launch("*/*") }
    }
    Attachments.list(ctx, id).forEach { f -> Text("📎 " + f.name, color = Dim, fontSize = 14.sp, maxLines = 1) }
}

// MARK: Scadenze

@Composable
fun DeadlinesScreen() {
    val ctx = LocalContext.current
    storeVersion()
    val tasks by Store.tasks.collectAsState()
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf(LocalDate.now().plusDays(30)) }
    var warn by remember { mutableStateOf(listOf(7, 1)) }
    var draft by remember { mutableStateOf("draft-" + System.nanoTime()) }
    var tick by remember { mutableStateOf(0) }
    val rows = tasks.filter { it.deadline && !it.done && it.due != null }.sortedBy { it.due }
    val done = tasks.filter { it.deadline && it.done }.sortedByDescending { it.completedAt }.take(10)

    var adding by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { SectionHeader("Nuova scadenza", Icons.Default.Edit) }
                IconButton({ adding = !adding }) { Icon(if (adding) Icons.Default.Close else Icons.Default.Add, if (adding) "Chiudi" else "Nuova scadenza", tint = Accent) }
            }
        }
        if (adding) item {
            CardBox {
                Field(title, { title = it }, "Cosa scade? Es. bollo auto, F24, relazione")
                ValueRow("Entro il", due.format(dateFmt)) { pickDate(ctx, due) { due = it } }
                key(tick) { AttachBar(draft) { tick++ } }
                Text("Avvisami", fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    listOf(30, 7, 3, 1).forEach { d ->
                        val on = d in warn
                        Pill((if (d == 1) "1 giorno" else "$d giorni") + " prima", if (on) Icons.Default.Check else null, if (on) Accent else Dim) {
                            warn = if (on) warn - d else warn + d
                        }
                    }
                }
            }
        }
        if (adding) item {
            Spacer(Modifier.height(10.dp))
            BigButton("Aggiungi scadenza", Icons.Default.Add, enabled = title.isNotBlank()) {
                val t = LocalTask(title = title.trim(), due = due, deadline = true, warnDays = warn)
                Attachments.move(ctx, draft, t.id)
                Store.upsert(t); Notifier.scheduleAll(ctx)
                adding = false; com.gianlucagiorgi.wilco.data.Feedback.ok("Scadenza aggiunta")
                title = ""; draft = "draft-" + System.nanoTime()
            }
        }
        item { SectionHeader("Tutte le scadenze", Icons.Default.HourglassBottom, rows.size) }
        if (rows.isEmpty()) item { CardBox { Text("Nessuna scadenza. Tocca + per aggiungerla.", color = Dim) } }
        else item {
            CardBox {
                rows.forEachIndexed { i, t ->
                    if (i > 0) HorizontalDivider(color = Card2)
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CheckBox(Accent, false, true) { Store.upsert(t.copy(done = true, completedAt = System.currentTimeMillis())); Notifier.scheduleAll(ctx) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f).clickable { pickDate(ctx, t.due!!) { d -> Store.upsert(t.copy(due = d)); Notifier.scheduleAll(ctx) } }) {
                            Text(t.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.due!!.format(dateFmt) + (WilcoLink.requestedBy(t)?.let { " · da $it" } ?: ""), color = Dim, fontSize = 14.sp)
                        }
                        val n = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), t.due!!)
                        Text(Fmt.inDays(t.due!!), color = if (n < 0) NowRed else if (n <= 7) Accent else Dim, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Caption("Tocca una scadenza per cambiare la data: se è condivisa su WILCO, cambia anche sull'altro telefono.")
        }
        if (done.isNotEmpty()) item {
            SectionHeader("Fatte", Icons.Default.Check, color = Dim)
            CardBox { done.forEach { Text("✓ " + it.title, color = Dim, modifier = Modifier.padding(vertical = 4.dp)) } }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

// MARK: In arrivo

@Composable
fun InboxScreen() {
    val ctx = LocalContext.current
    storeVersion()
    val tasks by Store.tasks.collectAsState()
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var person by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var due by remember { mutableStateOf(LocalDate.now().plusDays(3)) }
    var draft by remember { mutableStateOf("draft-" + System.nanoTime()) }
    var tick by remember { mutableStateOf(0) }
    var askName by remember { mutableStateOf(Settings.myName.isBlank()) }
    var asking by remember { mutableStateOf(false) }
    var reminding by remember { mutableStateOf<LocalTask?>(null) }
    val shared = remember(tasks, tick) { WilcoLink.events }
    val waiting = tasks.filter { it.person != null && !it.done }.sortedBy { it.due }
    val received = tasks.filter { WilcoLink.isReceived(it.id) && !it.done }

    fun share(url: String, t: LocalTask) {
        val msg = "Ciao ${t.person}, ti ho affidato su WILCO: \"${t.title}\" entro il ${t.due?.format(Fmt.dmy)}.\nAprila qui: $url"
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), "Manda la richiesta"))
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (shared.isNotEmpty()) {
            item { SectionHeader("Ricevuti su WILCO", Icons.Default.Inbox, shared.size) }
            item {
                CardBox {
                    shared.forEachIndexed { i, e ->
                        if (i > 0) HorizontalDivider(color = Card2, modifier = Modifier.padding(vertical = 6.dp))
                        val dt = java.time.Instant.ofEpochMilli(e.start).atZone(java.time.ZoneId.systemDefault())
                        Text(e.title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Da ${e.from} · " + Fmt.cap(dt.toLocalDate().format(dateFmt)) + (if (e.allDay) "" else " alle " + dt.toLocalTime().format(Fmt.time)) +
                            (e.place?.let { " · $it" } ?: ""), color = Dim)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                            Pill("Inserisci", Icons.Default.Add, Accent) {
                                val r = WilcoLink.insert(ctx, e)
                                if (r.isEmpty()) com.gianlucagiorgi.wilco.data.Feedback.red("Non sono riuscito a inserirlo nel calendario. Riprova.")
                                else com.gianlucagiorgi.wilco.data.Feedback.ok(r)
                                tick++
                            }
                            Pill("Ignora", Icons.Default.Close, Dim) { WilcoLink.events = WilcoLink.events.filter { it.id != e.id }; tick++ }
                        }
                    }
                }
            }
        }
        if (received.isNotEmpty()) {
            item { SectionHeader("Ti hanno chiesto", Icons.Default.Inbox, received.size) }
            item {
                CardBox {
                    received.forEach { t ->
                        Text(t.title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Da ${WilcoLink.requestedBy(t) ?: "un collega"} · entro il ${t.due?.format(dateFmt)}", color = Dim)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                            if (com.gianlucagiorgi.wilco.data.Features.WILCO_BUTTON.on) Pill("WILCO", Icons.Default.ThumbUp, Accent) {
                                pickDate(ctx, t.due ?: LocalDate.now()) { d ->
                                    if (WilcoLink.acknowledge(t.id, d)) com.gianlucagiorgi.wilco.data.Feedback.ok("Mandato: WILCO, entro il ${d.format(Fmt.dmy)}")
                                }
                            }
                            Pill("Fatto", Icons.Default.Check, Ok) {
                                Store.upsert(t.copy(done = true, completedAt = System.currentTimeMillis())); WilcoLink.reportDone(t.id, true)
                            }
                        }
                        Attachments.list(ctx, t.id).forEach { f ->
                            Text("📎 " + f.name, color = Accent, modifier = Modifier.clickable {
                                val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                                ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, ctx.contentResolver.getType(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                            }.padding(vertical = 3.dp))
                        }
                        HorizontalDivider(color = Card2, modifier = Modifier.padding(vertical = 6.dp))
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.weight(1f)) { SectionHeader("Chiedi a qualcuno", Icons.Default.Edit) }
                IconButton({ asking = !asking }) { Icon(if (asking) Icons.Default.Close else Icons.Default.Add, if (asking) "Chiudi" else "Chiedi a qualcuno", tint = Accent) }
            }
            if (!asking) Caption("Tocca + per chiedere una cosa a qualcuno: WILCO te la ricorda e ti aiuta a sollecitarla.")
        }
        if (asking) item {
            CardBox {
                if (askName) {
                    Text("Come ti chiami? Lo vede chi riceve le tue richieste.", color = Dim, fontSize = 14.sp)
                    var n by remember { mutableStateOf("") }
                    Field(n, { n = it }, "Nome e cognome")
                    Pill("Salva", Icons.Default.Check, Accent, Modifier.padding(top = 6.dp)) { Settings.myName = n.trim(); askName = n.isBlank() }
                    Spacer(Modifier.height(10.dp))
                }
                Field(title, { title = it }, "Cosa ti deve consegnare? (es. ricetta)")
                Spacer(Modifier.height(8.dp))
                Field(person, { person = it }, "Chi? Scrivi il nome")
                if (person.isNotBlank() && WilcoLink.isOnWilco(person)) Text("✓ Già su WILCO: arriva direttamente sul suo telefono", color = Ok, fontSize = 13.sp)
                ValueRow("Entro il", due.format(dateFmt)) { pickDate(ctx, due) { due = it } }
                Field(notes, { notes = it }, "Note (facoltativo)", singleLine = false)
                key(tick) { AttachBar(draft) { tick++ } }
            }
        }
        if (asking) item {
            Spacer(Modifier.height(10.dp))
            BigButton("Aggiungi", Icons.Default.Add, enabled = title.isNotBlank() && person.isNotBlank()) {
                asking = false
                val t = LocalTask(title = title.trim(), person = person.trim(), due = due, notes = notes.trim().ifEmpty { null },
                    followUp = LocalDate.now().plusDays(2))
                Attachments.move(ctx, draft, t.id)
                Store.upsert(t)
                title = ""; person = ""; notes = ""; draft = "draft-" + System.nanoTime()
                scope.launch {
                    when (val r = WilcoLink.delegate(t)) {
                        is WilcoLink.SendResult.Sent -> com.gianlucagiorgi.wilco.data.Feedback.ok("Arrivata a ${t.person} su WILCO")
                        is WilcoLink.SendResult.InviteLink -> share(r.url, t)
                        else -> com.gianlucagiorgi.wilco.data.Feedback.ok("Salvata qui. Non sono riuscito a mandarla: riprova da Sollecita.")
                    }
                }
            }
        }
        item { SectionHeader("Aspetti da altri", Icons.Default.Inbox, waiting.size.takeIf { it > 0 }) }
        if (waiting.isEmpty()) item {
            CardBox { Text("Niente in attesa.", color = Dim) }
        } else items(waiting, key = { it.id }) { t ->
            val late = (t.due ?: LocalDate.MAX).isBefore(LocalDate.now())
            CardBox(Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Person, null, tint = Accent, modifier = Modifier.size(22.dp).clip(CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(t.person ?: "", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    WilcoLink.acked[t.id]?.let { Text("WILCO ✓", color = Ok, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                }
                Text(t.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp))
                Text("Entro il " + (t.due?.format(dateFmt) ?: "—") + if (late) " · in ritardo" else "", color = if (late) NowRed else Dim, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Pill("Ricevuto", Icons.Default.Check, Ok) { Store.upsert(t.copy(done = true, completedAt = System.currentTimeMillis())); com.gianlucagiorgi.wilco.data.Feedback.ok("Ricevuto"); com.gianlucagiorgi.wilco.data.Feedback.tick() }
                    Pill("Ricordaglielo", Icons.Default.NotificationsActive, Accent) { reminding = t }
                    if (!WilcoLink.viaWilco(t.id)) Pill("Manda su WILCO", Icons.Default.Send, Color(0xFF0A84FF)) {
                        scope.launch {
                            when (val r = WilcoLink.delegate(t)) {
                                is WilcoLink.SendResult.InviteLink -> share(r.url, t)
                                is WilcoLink.SendResult.Sent -> com.gianlucagiorgi.wilco.data.Feedback.ok("Arrivata su WILCO")
                                else -> com.gianlucagiorgi.wilco.data.Feedback.ok("Non riesco a mandarla ora")
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
    reminding?.let { RemindSheet(it) { reminding = null } }
}

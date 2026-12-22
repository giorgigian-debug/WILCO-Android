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


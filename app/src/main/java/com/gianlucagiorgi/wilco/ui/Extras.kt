package com.gianlucagiorgi.wilco.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.AgendaItem
import com.gianlucagiorgi.wilco.data.Checklists
import com.gianlucagiorgi.wilco.data.DayFuel
import com.gianlucagiorgi.wilco.data.Features
import com.gianlucagiorgi.wilco.data.Feedback
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.LocalTask
import com.gianlucagiorgi.wilco.data.Move
import com.gianlucagiorgi.wilco.data.Store
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

// MARK: Conferme e festa

/** Banner verde al centro dopo ogni azione ("Di nuovo da fare" in rosso). */
@Composable
fun BannerHost() {
    val b by Feedback.banner.collectAsState()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(b?.id) {
        if (b == null) return@LaunchedEffect
        visible = true; delay(1600); visible = false
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(visible && b != null, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut()) {
            val x = b ?: return@AnimatedVisibility
            Text(
                x.text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(32.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (x.red) NowRed else Ok).padding(horizontal = 22.dp, vertical = 14.dp),
            )
        }
    }
}

/** Festa quando spunti l'ultima cosa di oggi. */
@Composable
fun CelebrationHost() {
    val c by Feedback.celebrate.collectAsState()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(c) { if (c == 0L) return@LaunchedEffect; delay(500); visible = true; delay(2600); visible = false }
    AnimatedVisibility(visible, enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).clickable { visible = false }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🎉", fontSize = 90.sp)
                Spacer(Modifier.height(12.dp))
                Text("GIORNATA COMPLETATA", color = Accent, fontWeight = FontWeight.Black, fontSize = 26.sp)
                Text("Tutto fatto per oggi. WILCO.", color = Color.White, fontSize = 17.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

// MARK: Spostare

/** Oggi · Domani · Lunedì · Altra data: uguale ovunque. */
@Composable
fun MoveRow(item: AgendaItem, showToday: Boolean = true, onDone: () -> Unit = {}) {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        if (showToday && item.day != Move.today) Pill("Oggi", Icons.Default.Replay, Accent, Modifier.weight(1f)) { Agenda.reschedule(ctx, item, Move.today); onDone() }
        Pill("Domani", Icons.Default.WbSunny, Accent, Modifier.weight(1f)) { Agenda.reschedule(ctx, item, Move.tomorrow); onDone() }
        Pill("Lunedì", Icons.Default.CalendarMonth, Color(0xFF0A84FF), Modifier.weight(1f)) { Agenda.reschedule(ctx, item, Move.monday); onDone() }
        Pill("Altra data", Icons.Default.Event, Color(0xFFBF5AF2), Modifier.weight(1f)) {
            pickDate(ctx, item.day.plusDays(2)) { Agenda.reschedule(ctx, item, it); onDone() }
        }
    }
}

// MARK: Carburante

@Composable
fun FuelGauge(items: List<AgendaItem>, day: LocalDate) {
    val busy = DayFuel.busy(items, day)
    val ratio = (busy.toFloat() / DayFuel.available).coerceIn(0f, 1f)
    val color = if (ratio >= 0.9f) NowRed else if (ratio >= 0.7f) Accent else Ok
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Icon(Icons.Default.LocalGasStation, null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(Card2)) {
            Box(Modifier.fillMaxWidth(ratio.coerceAtLeast(0.02f)).height(6.dp).clip(CircleShape).background(color))
        }
        Spacer(Modifier.width(8.dp))
        Text(if (ratio >= 0.9f) "Giornata piena · ${DayFuel.label(busy)}" else "${DayFuel.label(busy)} su ${DayFuel.label(DayFuel.available)}",
            color = if (ratio >= 0.9f) NowRed else Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

// MARK: Fatti del giorno

@Composable
fun DoneSheet(day: LocalDate, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val v = storeVersion()
    val items = remember(v, day) { Agenda.items(ctx, day, day) }
    val done = items.filter { it.done }
    FullSheet("Fatti del giorno", onClose) {
        item {
            Text("${done.size}/${items.size}", color = Accent, fontSize = 48.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 8.dp))
            Text(Fmt.relDay(day) + " · fatti", color = Dim, fontSize = 17.sp, modifier = Modifier.padding(bottom = 12.dp))
            CardBox {
                if (done.isEmpty()) Text("Ancora niente di spuntato.", color = Dim)
                done.forEach { ItemRow(it) {} }
            }
            Caption("Tocca la casella per rimettere un impegno da fare.")
        }
    }
}

// MARK: Scelta del profilo (primo avvio)

@Composable
fun ProfilePickScreen(onDone: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().padding(20.dp)) {
        item {
            Text("Come usi WILCO?", fontSize = 30.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 20.dp))
            Text("Scegli un punto di partenza. Ogni funzione si accende e si spegne quando vuoi da Impostazioni → Funzioni WILCO.",
                color = Dim, fontSize = 16.sp, modifier = Modifier.padding(vertical = 12.dp))
        }
        Features.Profile.entries.forEach { p ->
            item {
                CardBox(Modifier.padding(vertical = 6.dp).clickable { Features.apply(p); onDone() }) {
                    Text(p.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Accent)
                    Text(p.subtitle, color = Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

// MARK: Check-list dentro gli impegni

@Composable
fun ChecklistCard(item: AgendaItem) {
    val list = remember(item.id) { mutableStateListOf<Checklists.Entry>().apply { addAll(Checklists.load(item)) } }
    var adding by remember { mutableStateOf<Checklists.Phase?>(null) }
    var text by remember { mutableStateOf("") }
    fun save() = Checklists.save(item, list.toList())

    SectionHeader("Check-list")
    CardBox {
        if (list.isEmpty() && item.isMeeting) {
            Pill("Usa il modello riunione", Icons.Default.Check, Accent) { list.addAll(Checklists.meetingTemplate); save() }
            Spacer(Modifier.height(8.dp))
        }
        Checklists.Phase.entries.forEach { ph ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Text(ph.label.uppercase(), color = Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("+ Aggiungi", color = Accent, fontSize = 14.sp, modifier = Modifier.clickable { adding = ph; text = "" }.padding(4.dp))
            }
            list.filter { it.phase == ph }.forEach { e ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    CheckBox(Accent, e.done, true) {
                        val i = list.indexOfFirst { it.id == e.id }; if (i >= 0) { list[i] = e.copy(done = !e.done); save() }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(e.text, modifier = Modifier.weight(1f), color = if (e.done) Dim else Color.White,
                        textDecoration = if (e.done) TextDecoration.LineThrough else null)
                    Icon(Icons.Default.Close, "Togli", tint = Dim, modifier = Modifier.size(18.dp).clickable { list.removeAll { it.id == e.id }; save() })
                }
            }
            if (adding == ph) {
                Field(text, { text = it }, "Scrivi e tocca Aggiungi")
                Row {
                    TextButton({ adding = null }) { Text("Annulla", color = Dim) }
                    TextButton({
                        if (text.isNotBlank()) { list += Checklists.Entry(text = text.trim(), phase = ph); save() }
                        adding = null
                    }) { Text("Aggiungi", color = Accent) }
                }
            }
        }
        val after = list.filter { it.phase == Checklists.Phase.AFTER && !it.done }
        if (after.isNotEmpty()) {
            HorizontalDivider(color = Card2, modifier = Modifier.padding(vertical = 10.dp))
            Pill("Le azioni del dopo diventano impegni (${after.size})", Icons.Default.Event, Accent, Modifier.fillMaxWidth()) {
                val day = maxOf(item.day.plusDays(1), LocalDate.now().plusDays(1))
                after.forEach { e ->
                    Store.upsert(LocalTask(title = e.text, due = day))
                    val i = list.indexOfFirst { it.id == e.id }; if (i >= 0) list[i] = e.copy(done = true)
                }
                save()
                Feedback.ok(if (after.size == 1) "1 impegno per " + Fmt.relDay(day).lowercase() else "${after.size} impegni per " + Fmt.relDay(day).lowercase())
            }
        }
    }
}

// MARK: Scrivi / Chiama

data class ContactInfo(val name: String, val phone: String?, val email: String?)

fun findContact(ctx: Context, name: String): ContactInfo? {
    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
    return runCatching {
        var id: Long? = null; var display = name
        ctx.contentResolver.query(
            Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(name)),
            arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME), null, null, null,
        )?.use { c -> if (c.moveToFirst()) { id = c.getLong(0); display = c.getString(1) ?: name } }
        val cid = id ?: return@runCatching null
        val phone = ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
            arrayOf(cid.toString()), null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        val email = ctx.contentResolver.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS), ContactsContract.CommonDataKinds.Email.CONTACT_ID + "=?",
            arrayOf(cid.toString()), null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        ContactInfo(display, phone, email)
    }.getOrNull()
}

/** WhatsApp / SMS / Email / Chiama per "Scrivi a Mirko", "Chiama Rossi", "Sollecita Rossi" e le deleghe. */
@Composable
fun ContactCard(person: String, subject: String) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val c = remember(person, granted) { findContact(ctx, person) }
    fun open(i: Intent) = runCatching { ctx.startActivity(i) }.onFailure { Feedback.red("App non trovata sul telefono") }
    val digits = c?.phone?.filter { it.isDigit() || it == '+' }
    SectionHeader("Contatta " + (c?.name ?: person))
    CardBox {
        if (!granted) {
            Text("Per trovare numero ed email di $person, WILCO legge la rubrica sul telefono. Non esce nulla.", color = Dim, fontSize = 14.sp)
            TextButton({ perm.launch(Manifest.permission.READ_CONTACTS) }) { Text("Consenti la rubrica", color = Accent) }
        } else if (c == null) Text("Nessun contatto \"$person\" in rubrica.", color = Dim, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            Pill("WhatsApp", Icons.Default.Chat, Ok, Modifier.weight(1f)) {
                val n = digits?.removePrefix("+")?.let { if (it.length <= 10) "39$it" else it }
                open(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + (n ?: "") + "?text=" + Uri.encode(subject))))
            }
            Pill("SMS", Icons.Default.Sms, Color(0xFF0A84FF), Modifier.weight(1f)) {
                open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + (digits ?: ""))).putExtra("sms_body", subject))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            Pill("Email", Icons.Default.Email, Accent, Modifier.weight(1f)) {
                open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + (c?.email ?: ""))).putExtra(Intent.EXTRA_SUBJECT, subject))
            }
            Pill("Chiama", Icons.Default.Call, Ok, Modifier.weight(1f)) {
                open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + (digits ?: ""))))
            }
        }
    }
}

// MARK: Dettatura

/** Pulsante microfono: detta in italiano e passa il testo. */
@Composable
fun MicButton(onText: (String) -> Unit) {
    val l = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK)
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onText)
    }
    Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Card2).clickable {
        runCatching {
            l.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Parla pure"))
        }.onFailure { Feedback.red("Dettatura non disponibile su questo telefono") }
    }, contentAlignment = Alignment.Center) { Icon(Icons.Default.Mic, "Detta", tint = Accent) }
}

// MARK: Condividi e Ricordaglielo

private fun sendTo(ctx: Context, pkg: String?, text: String, subject: String? = null) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    subject?.let { i.putExtra(Intent.EXTRA_SUBJECT, it) }
    if (pkg != null) i.setPackage(pkg)
    runCatching { ctx.startActivity(if (pkg == null) Intent.createChooser(i, "Condividi") else i) }
        .onFailure { Feedback.red("App non installata sul telefono") }
}

/** Testo semplice di un impegno, per Mail, WhatsApp, SMS… */
fun shareText(i: AgendaItem): String = buildString {
    append(i.title).append("\n")
    append(Fmt.cap(i.start.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", Fmt.it))))
    if (i.hasTime && !i.allDay) append(" · ").append(i.start.format(Fmt.time)).append("–").append(i.end.format(Fmt.time))
    i.location?.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
    i.meetingLink?.let { append("\n").append(it) }
}

/** Condividi un impegno: WILCO (contatti con la W), Mail, WhatsApp, SMS, Teams, Slack, Altro. */
@Composable
fun ShareSheet(item: AgendaItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val people = remember { com.gianlucagiorgi.wilco.link.WilcoLink.people }
    val text = shareText(item)
    FullSheet("Condividi", onClose) {
        item {
            Text(item.displayTitle, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
            SectionHeader("Su WILCO")
            CardBox {
                if (people.isEmpty()) Text("Nessun contatto con WILCO. Attiva Impostazioni → Contatti su WILCO.", color = Dim, fontSize = 14.sp)
                people.forEach { p ->
                    Row(Modifier.fillMaxWidth().clickable {
                        scope.launch {
                            if (com.gianlucagiorgi.wilco.link.WilcoLink.sendEvent(item, p)) { Feedback.ok("Mandato a $p su WILCO"); onClose() }
                            else Feedback.red("Non sono riuscito a mandarlo. Riprova.")
                        }
                    }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                            Text("W", color = Color.Black, fontWeight = FontWeight.Black)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(p, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Text("Manda", color = Accent, fontWeight = FontWeight.Bold)
                    }
                }
                Caption("Lo riceve in In arrivo e lo inserisce nel suo calendario con un tocco.")
            }
            SectionHeader("Altre app")
            CardBox {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Mail", Icons.Default.Email, Accent, Modifier.weight(1f)) {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_SUBJECT, item.title).putExtra(Intent.EXTRA_TEXT, text)) }
                    }
                    Pill("WhatsApp", Icons.Default.Chat, Ok, Modifier.weight(1f)) { sendTo(ctx, "com.whatsapp", text) }
                    Pill("SMS", Icons.Default.Sms, Color(0xFF0A84FF), Modifier.weight(1f)) {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", text)) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Teams", Icons.Default.Chat, Color(0xFF6264A7), Modifier.weight(1f)) { sendTo(ctx, "com.microsoft.teams", text) }
                    Pill("Slack", Icons.Default.Chat, Color(0xFF4A154B), Modifier.weight(1f)) { sendTo(ctx, "com.Slack", text) }
                    Pill("Altro", Icons.Default.Event, Dim, Modifier.weight(1f)) { sendTo(ctx, null, text, item.title) }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** Un solo "Ricordaglielo", poi la scelta: su WILCO (con la W) o Mail, WhatsApp, SMS, Chiama, Teams, Slack. */
@Composable
fun RemindSheet(t: LocalTask, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val person = t.person ?: ""
    val c = remember(person) { findContact(ctx, person) }
    val digits = c?.phone?.filter { it.isDigit() || it == '+' }
    val msg = "Ciao $person, ti ricordo \"${t.title}\"" + (t.due?.let { " entro il " + it.format(Fmt.dmy) } ?: "") + ". Grazie!"
    val onWilco = com.gianlucagiorgi.wilco.link.WilcoLink.viaWilco(t.id) || com.gianlucagiorgi.wilco.link.WilcoLink.pair(person) != null
    fun open(i: Intent) = runCatching { ctx.startActivity(i) }.onFailure { Feedback.red("App non trovata sul telefono") }
    FullSheet("Ricordaglielo", onClose) {
        item {
            Text("$person · ${t.title}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 8.dp))
            if (onWilco) {
                BigButton("Su WILCO", Icons.Default.Check) {
                    scope.launch {
                        if (com.gianlucagiorgi.wilco.link.WilcoLink.nudge(t)) { Feedback.ok("Promemoria mandato su WILCO"); onClose() }
                        else Feedback.red("Non ha ancora aperto il tuo link: usa un'altra app")
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            CardBox {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("WhatsApp", Icons.Default.Chat, Ok, Modifier.weight(1f)) {
                        val n = digits?.removePrefix("+")?.let { if (it.length <= 10) "39$it" else it }
                        open(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + (n ?: "") + "?text=" + Uri.encode(msg))))
                    }
                    Pill("SMS", Icons.Default.Sms, Color(0xFF0A84FF), Modifier.weight(1f)) {
                        open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + (digits ?: ""))).putExtra("sms_body", msg))
                    }
                    Pill("Mail", Icons.Default.Email, Accent, Modifier.weight(1f)) {
                        open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + (c?.email ?: ""))).putExtra(Intent.EXTRA_SUBJECT, t.title).putExtra(Intent.EXTRA_TEXT, msg))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Chiama", Icons.Default.Call, Ok, Modifier.weight(1f)) { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + (digits ?: "")))) }
                    Pill("Teams", Icons.Default.Chat, Color(0xFF6264A7), Modifier.weight(1f)) { sendTo(ctx, "com.microsoft.teams", msg) }
                    Pill("Slack", Icons.Default.Chat, Color(0xFF4A154B), Modifier.weight(1f)) { sendTo(ctx, "com.Slack", msg) }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

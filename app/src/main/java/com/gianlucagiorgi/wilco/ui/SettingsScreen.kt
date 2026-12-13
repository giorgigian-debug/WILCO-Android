package com.gianlucagiorgi.wilco.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gianlucagiorgi.wilco.BuildConfig
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.Settings
import com.gianlucagiorgi.wilco.data.Store
import com.gianlucagiorgi.wilco.link.WilcoLink
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    storeVersion()
    val scope = rememberCoroutineScope()
    val cals = remember { Agenda.calendars(ctx) }
    var confirmWipe by remember { mutableStateOf(false) }
    val contactsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) scope.launch { val n = WilcoLink.scanContacts(); com.gianlucagiorgi.wilco.data.Feedback.ok("$n contatti hanno WILCO") }
    }

    FullSheet("Impostazioni", onClose, "Fine") {
        item { Group("Profilo") {
            var name by remember { mutableStateOf(Settings.myName) }
            Field(name, { name = it; Settings.myName = it.trim() }, "Il tuo nome (lo vede chi riceve le tue richieste)")
        } }
        item { Group("Calendari mostrati") {
            if (cals.isEmpty()) Text("Dai a WILCO il permesso di leggere il calendario (Impostazioni Android → App → WILCO → Autorizzazioni).", color = Dim)
            cals.forEach { c ->
                val hidden = c.id.toString() in Store.hiddenCalendars
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(c.color)))
                    Column(Modifier.weight(1f).padding(start = 10.dp)) { Text(c.name); Text(c.account, color = Dim, fontSize = 12.sp) }
                    Switch(!hidden, { on -> Store.hiddenCalendars = if (on) Store.hiddenCalendars - c.id.toString() else Store.hiddenCalendars + c.id.toString() },
                        colors = SwitchDefaults.colors(checkedTrackColor = Ok))
                }
            }
        } }
        item { RitualTimes(debrief = false); RitualTimes(debrief = true) }
        item { Group("Link fissi delle riunioni") {
            com.gianlucagiorgi.wilco.data.MeetingLinks.kinds.forEach { k ->
                var u by remember { mutableStateOf(com.gianlucagiorgi.wilco.data.MeetingLinks.get(k)) }
                Text(k, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                Field(u, { u = it; com.gianlucagiorgi.wilco.data.MeetingLinks.set(k, it) }, "https://…")
            }
            Caption("Li salvi una volta e li metti con un tocco in un nuovo impegno.")
        } }
        item { Group("Funzioni WILCO") {
            com.gianlucagiorgi.wilco.data.Features.entries.forEach { f ->
                Toggle(f.title, f.on) { f.on = it; com.gianlucagiorgi.wilco.notify.Notifier.scheduleAll(ctx) }
                Text(f.subtitle, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
            }
            if (com.gianlucagiorgi.wilco.data.Features.AUTO_FOLLOW_UP.on) {
                val n = com.gianlucagiorgi.wilco.data.Features.followUpDays
                ValueRow("Sollecita ogni", "$n giorni") {
                    com.gianlucagiorgi.wilco.data.Features.followUpDays = if (n >= 7) 1 else n + 1
                }
            }
            Link("Revisione settimanale") { com.gianlucagiorgi.wilco.Nav.sheet.value = com.gianlucagiorgi.wilco.Sheet.REVIEW }
        } }
        item { Group("Da spuntare") {
            val d = com.gianlucagiorgi.wilco.data.Features.backlogDays
            ValueRow("Eventi non spuntati restano per", "$d giorni") {
                com.gianlucagiorgi.wilco.data.Features.backlogDays = when (d) { 3 -> 7; 7 -> 14; 14 -> 30; else -> 3 }
            }
            Caption("Le attività di WILCO restano finché non le spunti o le sposti.")
        } }
        item { Group("Aspetto") {
            val cur = com.gianlucagiorgi.wilco.data.TextSize.current
            Text("Dimensione del testo", fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                com.gianlucagiorgi.wilco.data.TextSize.entries.forEach { t ->
                    Pill(t.label, null, if (t == cur) Accent else Dim, Modifier.weight(1f)) { com.gianlucagiorgi.wilco.data.TextSize.current = t }
                }
            }
            Toggle("Titoli in MAIUSCOLO", Settings.upperTitles) { Settings.upperTitles = it }
        } }
        item { Group("Contatti su WILCO") {
            Toggle("Fatti trovare dai colleghi", WilcoLink.discoverable) { WilcoLink.discoverable = it; scope.launch { WilcoLink.publishPhone() } }
            if (WilcoLink.discoverable) {
                var ph by remember { mutableStateOf(WilcoLink.myPhone) }
                Field(ph, { ph = it; WilcoLink.myPhone = it }, "Il tuo numero (+39…)")
                TextButton({ scope.launch { WilcoLink.publishPhone(); com.gianlucagiorgi.wilco.data.Feedback.ok("Fatto") } }) { Text("Salva numero", color = Accent) }
            }
            Toggle("Trova chi ha WILCO in rubrica", WilcoLink.findContacts) {
                WilcoLink.findContacts = it
                if (it) contactsPerm.launch(android.Manifest.permission.READ_CONTACTS)
            }
            Caption("Partono solo impronte dei numeri (SHA-256), mai i numeri o i nomi. Chi ha WILCO riceve le tue deleghe direttamente.")
        } }
        item { Group("Privacy") {
            Toggle("Invio all'AI esterna (Claude)", Settings.aiConsent) { Settings.aiConsent = it }
            Caption("Se è spento risponde solo il calcolo sul telefono. Se è acceso, a Claude arrivano solo la domanda, titoli, giorni, orari e calendari.")
            Link("Informativa privacy") { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.SERVER_URL + "/privacy"))) }
            Link("Termini d'uso") { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.SERVER_URL + "/termini"))) }
            Link("Assistenza") { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.SERVER_URL + "/assistenza"))) }
            Spacer(Modifier.height(8.dp))
            if (!confirmWipe) Text("Elimina tutto", color = NowRed, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { confirmWipe = true }.padding(vertical = 8.dp))
            else Row {
                Text("Sicuro? Cancella attività, collegamenti e dati sul server.", color = NowRed, modifier = Modifier.weight(1f))
                TextButton({ scope.launch { WilcoLink.forget(); Store.wipe(); confirmWipe = false; onClose() } }) { Text("Elimina", color = NowRed) }
            }
        } }
        item { Text("WILCO per Android ${BuildConfig.VERSION_NAME}", color = Dim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center) }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Text(title.uppercase(), color = Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, top = 18.dp, bottom = 6.dp))
    CardBox { content() }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Switch(v, { v = it; onChange(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Ok))
    }
}

@Composable
private fun Link(label: String, onClick: () -> Unit) {
    Text(label, color = Accent, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp))
    HorizontalDivider(color = Card2)
}

/** Benvenuto: 4 pagine saltabili sul cuore di WILCO. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pages = listOf(
        Triple(Icons.Default.CalendarMonth, "Benvenuto in WILCO", "La tua agenda da manager: calendari e attività in un colpo d'occhio, con la linea rossa che ti dice dove sei nella giornata."),
        Triple(Icons.Default.Widgets, "Il widget è il cuore", "Mettilo nella Home: oggi e domani, cosa hai fatto e cosa manca, senza aprire l'app."),
        Triple(Icons.Default.WbSunny, "Briefing e debriefing", "La mattina sai cosa ti aspetta, la sera chiudi la giornata: fatto, domani, lunedì o delega."),
        Triple(Icons.Default.Group, "Delega e ricevi", "Affida una cosa a un collega: se ha WILCO gli arriva sul telefono, con scadenza allineata. Rispondi WILCO e lui lo sa."),
        Triple(Icons.Default.Lock, "Privacy prima di tutto", "I tuoi dati restano sul telefono. Le deleghe viaggiano cifrate e il server le cancella appena consegnate."),
    )
    val state = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().padding(24.dp)) {
        Row { Spacer(Modifier.weight(1f)); TextButton(onDone) { Text("Salta", color = Dim) } }
        HorizontalPager(state, Modifier.weight(1f)) { i ->
            val (icon, title, body) = pages[i]
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                PageIcon(icon)
                Spacer(Modifier.height(28.dp))
                Text(title, fontSize = 28.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                Text(body, fontSize = 17.sp, color = Dim, textAlign = TextAlign.Center)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            pages.indices.forEach { i ->
                Box(Modifier.padding(4.dp).size(if (state.currentPage == i) 10.dp else 7.dp).clip(CircleShape).background(if (state.currentPage == i) Accent else Card2))
            }
        }
        BigButton(if (state.currentPage == pages.size - 1) "Inizia" else "Avanti", Icons.Default.ArrowForward) {
            if (state.currentPage == pages.size - 1) onDone() else scope.launch { state.animateScrollToPage(state.currentPage + 1) }
        }
    }
}

@Composable
private fun PageIcon(icon: ImageVector) {
    Box(Modifier.size(120.dp).clip(CircleShape).background(Accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(60.dp))
    }
}


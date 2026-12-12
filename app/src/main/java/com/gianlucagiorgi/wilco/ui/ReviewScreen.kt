package com.gianlucagiorgi.wilco.ui

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.core.content.FileProvider
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.AgendaItem
import com.gianlucagiorgi.wilco.data.Feedback
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.LocalTask
import com.gianlucagiorgi.wilco.data.Slips
import com.gianlucagiorgi.wilco.data.Store
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Numeri della settimana: chiusi, slittati, % completamento, cronici (rimandati ≥ 3 volte). */
data class WeekReport(
    val from: LocalDate, val to: LocalDate,
    val total: Int, val done: Int, val slipped: List<AgendaItem>, val chronic: List<AgendaItem>, val open: List<AgendaItem>,
) {
    val pct: Int get() = if (total == 0) 100 else done * 100 / total

    companion object {
        fun build(ctx: Context): WeekReport {
            val today = LocalDate.now()
            val from = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val to = from.plusDays(6)
            val week = Agenda.items(ctx, from, to)
            val untilToday = week.filter { !it.day.isAfter(today) }
            val since = from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val around = Agenda.items(ctx, today.minusDays(30), today.plusDays(60))
            return WeekReport(
                from, to, untilToday.size, untilToday.count { it.done },
                slipped = around.filter { !it.done && Slips.movedSince(it, since) },
                chronic = around.filter { !it.done && Slips.count(it) >= 3 }.distinctBy { Slips.base(it) },
                open = untilToday.filter { !it.done },
            )
        }
    }
}

@Composable
fun ReviewScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val v = storeVersion()
    val r = remember(v) { WeekReport.build(ctx) }
    var delegating by remember { mutableStateOf<AgendaItem?>(null) }

    FullSheet("Revisione settimanale", onClose) {
        item {
            CardBox {
                Text("LA SETTIMANA", fontSize = 28.sp, fontWeight = FontWeight.Black)
                Text(Fmt.cap(r.from.format(Fmt.dayShort)) + " – " + r.to.format(Fmt.dayShort), color = Dim, fontSize = 17.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("${r.done}/${r.total}", "chiusi", Ok, Modifier.weight(1f))
                    Tile("${r.pct}%", "completamento", if (r.pct >= 75) Ok else if (r.pct >= 50) Accent else NowRed, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile("${r.slipped.size}", "slittati", Accent, Modifier.weight(1f))
                    Tile("${r.chronic.size}", "cronici", NowRed, Modifier.weight(1f))
                }
            }
        }
        if (r.chronic.isNotEmpty()) item {
            SectionHeader("Cronici", Icons.Default.Warning, r.chronic.size, NowRed)
            Caption("Rimandati 3 volte o più: decidi una volta per tutte.")
            CardBox {
                r.chronic.forEachIndexed { i, it ->
                    if (i > 0) HorizontalDivider(color = Card2, modifier = Modifier.padding(vertical = 6.dp))
                    Text(it.displayTitle, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Rimandato ${Slips.count(it)} volte · ora " + Fmt.relDay(it.day).lowercase(), color = Dim, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Pill("Delega", Icons.Default.Person, Color(0xFFBF5AF2), Modifier.weight(1f)) { delegating = it }
                        Pill("Fissa data", Icons.Default.Event, Accent, Modifier.weight(1f)) {
                            pickDate(ctx, it.day) { d -> Agenda.reschedule(ctx, it, d, quiet = true); Slips.reset(it); Feedback.ok("Data fissata " + d.format(Fmt.dayShort)) }
                        }
                        Pill("Elimina", Icons.Default.Delete, NowRed, Modifier.weight(1f)) {
                            if (it.taskId != null) Store.remove(it.taskId) else it.eventId?.let { id -> Agenda.deleteEvent(ctx, id) }
                            Slips.reset(it); Feedback.ok("Eliminato")
                        }
                    }
                }
            }
        }
        if (r.slipped.isNotEmpty()) item {
            SectionHeader("Slittati questa settimana", null, r.slipped.size)
            CardBox { r.slipped.forEach { ItemRow(it) {} } }
        }
        if (r.open.isNotEmpty()) item {
            SectionHeader("Rimasti aperti", null, r.open.size)
            CardBox { r.open.forEach { ItemRow(it) {} } }
        }
        item {
            Spacer(Modifier.height(16.dp))
            BigButton("Rapporto in PDF", Icons.Default.Description) { sharePdf(ctx, r) }
            Caption("Il PDF si crea sul telefono: scegli tu se tenerlo o inviarlo.")
            Spacer(Modifier.height(40.dp))
        }
    }
    delegating?.let { d ->
        DelegateSheet(d.title, onClose = { delegating = null }) { name ->
            Store.upsert(LocalTask(title = d.title, person = name, due = LocalDate.now().plusDays(3), followUp = LocalDate.now().plusDays(2)))
            if (d.taskId != null) Store.remove(d.taskId) else Store.setEventDone(d.id, true)
            Slips.reset(d); Feedback.ok("Affidato a $name"); delegating = null
        }
    }
}

/** Rapporto della settimana in PDF (A4), condiviso con l'app che scegli. */
fun sharePdf(ctx: Context, r: WeekReport) {
    val doc = PdfDocument()
    val w = 595; val h = 842
    var page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
    var y = 60f
    val title = Paint().apply { textSize = 24f; typeface = Typeface.DEFAULT_BOLD; color = 0xFFFF9500.toInt() }
    val head = Paint().apply { textSize = 14f; typeface = Typeface.DEFAULT_BOLD }
    val body = Paint().apply { textSize = 12f }
    fun line(t: String, p: Paint, gap: Float = 18f) {
        if (y > h - 50) { doc.finishPage(page); page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, doc.pages.size + 1).create()); y = 60f }
        page.canvas.drawText(t.take(90), 48f, y, p); y += gap
    }
    line("WILCO · Revisione settimanale", title, 30f)
    line(Fmt.cap(r.from.format(Fmt.dayLong)) + " – " + r.to.format(Fmt.dayLong), body, 28f)
    line("Chiusi: ${r.done} su ${r.total} (${r.pct}%)", head)
    line("Slittati: ${r.slipped.size} · Cronici: ${r.chronic.size}", head, 28f)
    fun section(name: String, list: List<AgendaItem>) {
        if (list.isEmpty()) return
        line(name, head, 22f)
        list.forEach { line("•  " + Fmt.relDay(it.day) + "  " + it.title + (if (Slips.count(it) > 0) "  (rimandato ${Slips.count(it)}×)" else ""), body) }
        y += 10f
    }
    section("Cronici (rimandati 3 volte o più)", r.chronic)
    section("Slittati", r.slipped)
    section("Rimasti aperti", r.open)
    doc.finishPage(page)
    val dir = File(ctx.filesDir, "attachments/report").apply { mkdirs() }
    val f = File(dir, "WILCO revisione ${r.from}.pdf")
    runCatching { f.outputStream().use { doc.writeTo(it) } }
    doc.close()
    val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    ctx.startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        "Rapporto della settimana"))
}

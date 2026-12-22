package com.gianlucagiorgi.wilco.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

data class CalendarInfo(val id: Long, val name: String, val account: String, val color: Int, val writable: Boolean)

/** Calendari del telefono (Google, Exchange, Samsung…) + attività di WILCO. */
object Agenda {
    fun canRead(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(ctx: Context): List<CalendarInfo> {
        if (!canRead(ctx)) return emptyList()
        val out = mutableListOf<CalendarInfo>()
        ctx.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(
                CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_COLOR,
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.VISIBLE,
            ), null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getInt(5) == 0) continue
                out += CalendarInfo(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getInt(3),
                    c.getInt(4) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR)
            }
        }
        return out
    }

    /** Impegni da [from] a [to] compresi, ordinati. */
    fun items(ctx: Context, from: LocalDate, to: LocalDate): List<AgendaItem> {
        val out = mutableListOf<AgendaItem>()
        val hidden = Store.hiddenCalendars
        if (canRead(ctx)) {
            val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(b, from.millis() - 86_400_000L)
            ContentUris.appendId(b, to.plusDays(1).millis() + 86_400_000L)
            ctx.contentResolver.query(
                b.build(),
                arrayOf(
                    CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.EVENT_LOCATION,
                    CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.SELF_ATTENDEE_STATUS,
                    CalendarContract.Instances.DESCRIPTION,
                ), null, null, CalendarContract.Instances.BEGIN + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    if (hidden.contains(c.getLong(8).toString())) continue
                    if (c.getInt(9) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val allDay = c.getInt(4) == 1
                    // gli eventi "tutto il giorno" sono in UTC: si leggono come date locali
                    val start = if (allDay) LocalDateTime.ofEpochSecond(c.getLong(2) / 1000, 0, ZoneOffset.UTC) else c.getLong(2).toLocal()
                    val end = if (allDay) LocalDateTime.ofEpochSecond(c.getLong(3) / 1000, 0, ZoneOffset.UTC) else c.getLong(3).toLocal()
                    // un evento di più giorni compare in ogni giorno toccato
                    var d = start.toLocalDate()
                    val last = if (allDay) end.toLocalDate().minusDays(1) else end.minusSeconds(1).toLocalDate()
                    while (!d.isAfter(last.coerceAtLeast(start.toLocalDate()))) {
                        if (!d.isBefore(from) && !d.isAfter(to)) {
                            val key = "ev:${c.getLong(0)}:${c.getLong(2)}"
                            val s = if (d == start.toLocalDate()) start else d.atStartOfDay()
                            // eventi di più giorni: ogni giorno si spunta da solo
                            val dayKey = key + if (d != start.toLocalDate()) ":$d" else ""
                            out += AgendaItem(
                                id = dayKey,
                                title = c.getString(1) ?: "(senza titolo)",
                                start = s, end = end, allDay = allDay || d != start.toLocalDate(), hasTime = !allDay,
                                calendar = c.getString(5) ?: "", color = c.getInt(6), kind = AgendaItem.Kind.EVENT,
                                done = Store.isEventDone(dayKey), location = c.getString(7), eventId = c.getLong(0), notes = c.getString(10),
                            )
                        }
                        d = d.plusDays(1)
                    }
                }
            }
        }
        // attività di WILCO con data (le cose da ricevere compaiono il giorno di consegna)
        Store.tasks.value.forEach { t ->
            val due = t.due ?: return@forEach
            if (due.isBefore(from) || due.isAfter(to)) return@forEach
            // richiesta ricevuta non ancora accettata (WILCO) né rifiutata: resta solo in In & Out
            if (com.gianlucagiorgi.wilco.link.WilcoLink.isPending(t.id)) return@forEach
            val s = due.atTime(t.time ?: LocalTime.MIDNIGHT)
            out += AgendaItem(
                id = "task:${t.id}", title = if (t.person != null) "${t.title} — da ${t.person}" else t.title,
                start = s, end = s.plusMinutes(if (t.time != null) (t.durationMin ?: 30).toLong() else 0), allDay = t.time == null, hasTime = t.time != null,
                calendar = "WILCO", color = 0xFFFF9500.toInt(), kind = AgendaItem.Kind.TASK, done = t.done, taskId = t.id,
            )
        }
        return out.sortedWith(compareBy<AgendaItem>({ it.day }, { !it.allDay }, { it.start }))
    }

    /** Arretrati: attività non fatte con data passata (ultimi 30 giorni). */
    fun overdue(): List<LocalTask> {
        val today = LocalDate.now()
        return Store.tasks.value.filter { !it.done && it.due != null && it.due.isBefore(today) && it.due.isAfter(today.minusDays(30)) }
    }

    /** Da spuntare: impegni dei giorni passati non spuntati (eventi fino a N giorni, attività di WILCO fino a 30). */
    fun backlog(ctx: Context): List<AgendaItem> {
        val today = LocalDate.now()
        val evFrom = today.minusDays(Features.backlogDays.toLong())
        return items(ctx, today.minusDays(30), today.minusDays(1)).filter { !it.done &&
            (it.kind == AgendaItem.Kind.TASK || !it.day.isBefore(evFrom)) }
    }

    fun toggle(item: AgendaItem) {
        val nowDone = !item.done
        when (item.kind) {
            AgendaItem.Kind.TASK -> Store.task(item.taskId!!)?.let {
                Store.upsert(it.copy(done = nowDone, completedAt = if (nowDone) System.currentTimeMillis() else null))
                com.gianlucagiorgi.wilco.link.WilcoLink.reportDone(it.id, nowDone)
            }
            AgendaItem.Kind.EVENT -> Store.setEventDone(item.id, nowDone)
        }
        Undo.push(Undo.Step.Toggle(if (nowDone) "spunta" else "tolta la spunta", item.id, item.taskId, item.done))
        if (nowDone) { Feedback.ok("Fatto"); Feedback.tick(); Feedback.checkDayDone(item.day) }
        else Feedback.red("Di nuovo da fare")
    }

    /** Sposta a un altro giorno: attività subito, eventi spostati nel calendario (stessa ora). */
    fun reschedule(ctx: Context, item: AgendaItem, day: LocalDate, quiet: Boolean = false): Boolean {
        val ok = move(ctx, item, day)
        if (ok) {
            if (day.isAfter(item.day)) Slips.add(item)
            if (!quiet) {
                Feedback.ok("Spostato " + Move.label(day)); Feedback.tick()
                // l'avevo mandato a qualcuno su WILCO: chiedo se mandare anche la modifica
                val to = com.gianlucagiorgi.wilco.link.WilcoLink.sharedWith(item)
                if (to.isNotEmpty()) com.gianlucagiorgi.wilco.ui.ResendAsk.req.value = com.gianlucagiorgi.wilco.ui.ResendAsk.Req(Slips.base(item), day, to)
            }
        } else if (!quiet) Feedback.red("Calendario in sola lettura: non si può spostare")
        return ok
    }

    private fun move(ctx: Context, item: AgendaItem, day: LocalDate): Boolean {
        if (item.kind == AgendaItem.Kind.TASK) {
            val t = Store.task(item.taskId!!) ?: return false
            Undo.push(Undo.Step.MoveTask("spostamento", t.id, t.due, t.time))
            Store.upsert(t.copy(due = day)); return true
        }
        val id = item.eventId ?: return false
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
        // valori originali per "Annulla"
        val orig = runCatching {
            ctx.contentResolver.query(uri, arrayOf(CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) to c.getLong(1) else null
            }
        }.getOrNull()
        val shift = Duration.between(item.start.toLocalDate().atStartOfDay(), day.atStartOfDay())
        val v = ContentValues()
        if (item.allDay && !item.hasTime) {
            val s = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
            v.put(CalendarContract.Events.DTSTART, s); v.put(CalendarContract.Events.DTEND, s + 86_400_000L)
        } else {
            v.put(CalendarContract.Events.DTSTART, item.start.plus(shift).millis())
            v.put(CalendarContract.Events.DTEND, item.end.plus(shift).millis())
        }
        val ok = runCatching { ctx.contentResolver.update(uri, v, null, null) > 0 }.getOrDefault(false)
        if (ok && orig != null) Undo.push(Undo.Step.MoveEvent("spostamento", id, orig.first, orig.second))
        Store.bump()
        return ok
    }

    /** Nuovo evento nel calendario scelto. */
    /** calendario in cui scrivere: quello scelto in WILCO, altrimenti il primo scrivibile. Restituisce id e nome. */
    fun defaultWritableCalendar(ctx: Context): kotlin.Pair<Long, String>? {
        val w = calendars(ctx).filter { it.writable && it.id.toString() !in Store.hiddenCalendars }
        val pref = Store.str("cal.default").toLongOrNull()
        val c = w.firstOrNull { it.id == pref } ?: w.firstOrNull() ?: return null
        return c.id to c.name
    }

    fun addEvent(ctx: Context, cal: Long, title: String, day: LocalDate, time: LocalTime?, minutes: Int = 60, location: String? = null, link: String? = null): Boolean =
        addEventId(ctx, cal, title, day, time, minutes, location, link) != null

    /** come addEvent, ma restituisce l'id dell'evento creato (null se non è riuscito) */
    fun addEventId(ctx: Context, cal: Long, title: String, day: LocalDate, time: LocalTime?, minutes: Int = 60, location: String? = null, link: String? = null): Long? {
        Store.setStr("cal.default", cal.toString())
        val v = ContentValues().apply {
            link?.takeIf { it.isNotBlank() }?.let { put(CalendarContract.Events.DESCRIPTION, it) }
            put(CalendarContract.Events.CALENDAR_ID, cal)
            put(CalendarContract.Events.TITLE, title)
            location?.let { put(CalendarContract.Events.EVENT_LOCATION, it) }
            if (time == null) {
                val s = day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
                put(CalendarContract.Events.DTSTART, s); put(CalendarContract.Events.DTEND, s + 86_400_000L)
                put(CalendarContract.Events.ALL_DAY, 1); put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
            } else {
                val s = day.atTime(time)
                put(CalendarContract.Events.DTSTART, s.millis()); put(CalendarContract.Events.DTEND, s.plusMinutes(minutes.toLong()).millis())
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            }
        }
        return runCatching { ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v)?.let { ContentUris.parseId(it) } }
            .getOrNull().also { Store.bump() }
    }

    /** cambia un evento già nel calendario (impegno ricevuto e poi modificato da chi l'ha mandato) */
    fun updateEvent(ctx: Context, id: Long, title: String, start: java.time.LocalDateTime, end: java.time.LocalDateTime?, allDay: Boolean, location: String?): Boolean {
        val v = ContentValues().apply {
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.EVENT_LOCATION, location ?: "")
            if (allDay) {
                val s = start.toLocalDate().atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
                put(CalendarContract.Events.DTSTART, s); put(CalendarContract.Events.DTEND, s + 86_400_000L)
                put(CalendarContract.Events.ALL_DAY, 1); put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
            } else {
                put(CalendarContract.Events.DTSTART, start.millis()); put(CalendarContract.Events.DTEND, (end ?: start.plusHours(1)).millis())
                put(CalendarContract.Events.ALL_DAY, 0); put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            }
        }
        return runCatching { ctx.contentResolver.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), v, null, null) > 0 }
            .getOrDefault(false).also { Store.bump() }
    }

    /** l'evento esiste ancora nel calendario? */
    fun eventExists(ctx: Context, id: Long): Boolean = runCatching {
        ctx.contentResolver.query(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), arrayOf(CalendarContract.Events._ID),
            CalendarContract.Events.DELETED + "=0", null, null)?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    fun deleteEvent(ctx: Context, id: Long) = runCatching {
        ctx.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null) > 0
    }.getOrDefault(false).also { Store.bump() }

    val zone: ZoneId get() = ZoneId.systemDefault()
}

/** Osservazioni calcolate sul telefono, senza AI: sovrapposizioni e impegni ripetuti. */
data class Insight(val key: String, val text: String, val day: LocalDate, val items: List<AgendaItem>)

object Insights {
    fun compute(items: List<AgendaItem>): List<Insight> {
        val out = mutableListOf<Insight>()
        val hidden = Store.prefs.getStringSet("insight.hidden", emptySet())!!
        items.filter { it.hasTime && !it.allDay && !it.done }.groupBy { it.day }.forEach { (day, list) ->
            val s = list.sortedBy { it.start }
            for (i in s.indices) for (j in i + 1 until s.size) {
                val a = s[i]; val b = s[j]
                if (b.start < a.end && a.title != b.title) {
                    val key = "ov:${a.id}|${b.id}"
                    if (key in hidden) continue
                    out += Insight(key, "${Fmt.relDay(day)} alle ${b.start.format(Fmt.time)} si sovrappongono ${a.displayTitle} e ${b.displayTitle}.", day, listOf(a, b))
                }
            }
        }
        return out.sortedBy { it.day }
    }
    fun hide(key: String) {
        val s = Store.prefs.getStringSet("insight.hidden", emptySet())!!.toMutableSet(); s += key
        Store.prefs.edit().putStringSet("insight.hidden", s).apply(); Store.bump()
    }
}

/** Testo dell'agenda per l'Assistente (solo titoli, giorni, orari e calendari). */
object AgendaExport {
    fun text(items: List<AgendaItem>): String = items.groupBy { it.day }.entries.joinToString("\n\n") { (d, list) ->
        Fmt.cap(d.format(Fmt.dayLong)) + ":\n" + list.joinToString("\n") {
            "- " + (if (it.done) "[x] " else "") + (if (it.hasTime && !it.allDay) it.start.format(Fmt.time) + " " else "Tutto il giorno: ") +
                it.title + " (" + it.calendar + ")"
        }
    }
}

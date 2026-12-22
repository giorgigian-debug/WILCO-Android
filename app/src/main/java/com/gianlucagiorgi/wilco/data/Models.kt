package com.gianlucagiorgi.wilco.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Un impegno in agenda: evento di calendario o attività di WILCO. */
data class AgendaItem(
    val id: String,              // "ev:<eventId>:<inizio>" oppure "task:<id>"
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val allDay: Boolean,
    val hasTime: Boolean,
    val calendar: String,
    val color: Int,
    val kind: Kind,
    val done: Boolean,
    val location: String? = null,
    val attendees: Int = 0,
    val eventId: Long? = null,
    val taskId: String? = null,
    val notes: String? = null,
) {
    enum class Kind { EVENT, TASK }
    /** link della riunione (Zoom, Meet, Teams…) nel luogo o nelle note */
    val meetingLink: String? get() = MeetingLinks.find(location ?: "") ?: MeetingLinks.find(notes ?: "")

    val day: LocalDate get() = start.toLocalDate()
    val displayTitle: String get() = TitleStyle.display(title)

    /** riunione: ha invitati, un link di videochiamata o lo dice il titolo */
    val isMeeting: Boolean
        get() = kind == Kind.EVENT && !allDay && (attendees > 1 || isVideoCall ||
            Regex("\\b(riunione|meeting|call|vtc|briefing|incontro)\\b", RegexOption.IGNORE_CASE).containsMatchIn(title))
    val isVideoCall: Boolean
        get() = Regex("zoom|teams|meet\\.google|webex|vtc", RegexOption.IGNORE_CASE)
            .containsMatchIn((location ?: "") + " " + title + " " + (notes ?: ""))
    /** scadenze anche dai calendari: "scadenza", "scade", "entro" nel titolo */
    val isDeadline: Boolean
        get() = Regex("\\b(scadenza|scade|entro)\\b", RegexOption.IGNORE_CASE).containsMatchIn(title)
}

/** Attività di WILCO (anche scadenze e cose da ricevere), salvata sul telefono. */
data class LocalTask(
    val id: String = java.util.UUID.randomUUID().toString(),
    val title: String,
    val due: LocalDate? = LocalDate.now(),
    val time: LocalTime? = null,
    val done: Boolean = false,
    val completedAt: Long? = null,
    val notes: String? = null,
    val person: String? = null,          // cosa deve consegnarmi qualcuno (In arrivo)
    val followUp: LocalDate? = null,
    val deadline: Boolean = false,       // scadenza vera e propria
    val warnDays: List<Int> = listOf(7, 1),
    val createdAt: Long = System.currentTimeMillis(),
    /** richiesta: null = cosa da fare, "deadline" = scadenza (con promemoria), "event" = impegno con ora e durata */
    val askKind: String? = null,
    /** durata di un impegno chiesto (minuti) */
    val durationMin: Int? = null,
)

object Fmt {
    val it: Locale = Locale.ITALIAN
    val time: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", it)
    val dayShort: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", it)
    val dayLong: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", it)
    val dmy: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", it)
    val monthYear: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM yy", it)

    fun cap(s: String) = s.replaceFirstChar { it.titlecase(Locale.ITALIAN) }

    fun relDay(d: LocalDate): String {
        val t = LocalDate.now()
        return when (d) {
            t -> "Oggi"; t.plusDays(1) -> "Domani"; t.minusDays(1) -> "Ieri"
            else -> cap(d.format(dayShort))
        }
    }
    fun inDays(d: LocalDate): String {
        val n = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), d)
        return when {
            n < 0 -> "scaduta da ${-n} gg"; n == 0L -> "oggi"; n == 1L -> "domani"; else -> "tra $n gg"
        }
    }
}

fun Long.toLocal(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
fun LocalDateTime.millis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
fun LocalDate.millis(): Long = atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** Titoli in maiuscolo come su iPhone (impostabile). */
object TitleStyle {
    var upper = true
    fun display(t: String): String {
        val clean = t.replace(Regex("\\s*\\(?[\\w.+-]+@[\\w-]+\\.[\\w.]+\\)?"), "").trim().ifEmpty { t }
        return if (upper) clean.uppercase(Locale.ITALIAN) else clean
    }
}

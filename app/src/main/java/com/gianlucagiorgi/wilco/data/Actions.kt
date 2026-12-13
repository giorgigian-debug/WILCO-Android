package com.gianlucagiorgi.wilco.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.CalendarContract
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/** Conferme a ogni azione (banner verde al centro, rosso per "Di nuovo da fare"), suono di spunta e festa. */
object Feedback {
    data class Banner(val text: String, val red: Boolean, val id: Long = System.nanoTime())
    val banner = MutableStateFlow<Banner?>(null)
    /** cambia quando l'ultima cosa di oggi è stata spuntata */
    val celebrate = MutableStateFlow(0L)
    private var app: Context? = null

    fun init(ctx: Context) { app = ctx.applicationContext }

    fun ok(text: String) { banner.value = Banner("✓ $text", false) }
    fun red(text: String) { banner.value = Banner(text, true) }

    /** piccolo click quando spunti (Funzioni → Suono di spunta) */
    fun tick() {
        val c = app ?: return
        if (Features.TICK_SOUND.on) runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 45)
            Handler(Looper.getMainLooper()).postDelayed({ tg.release() }, 200)
        }
        runCatching {
            val v = c.getSystemService(Vibrator::class.java)
            if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            else v.vibrate(VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun checkDayDone(day: LocalDate) {
        val c = app ?: return
        if (day != LocalDate.now() || !Features.DAY_DONE.on) return
        val today = Agenda.items(c, day, day)
        if (today.isNotEmpty() && today.all { it.done }) celebrate.value = System.currentTimeMillis()
    }

    fun context(): Context? = app
}

/** Spostare un impegno: sempre Oggi · Domani · Lunedì · Altra data, uguale ovunque. */
object Move {
    val today: LocalDate get() = LocalDate.now()
    val tomorrow: LocalDate get() = today.plusDays(1)
    val monday: LocalDate get() = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))

    fun label(d: LocalDate): String = when (d) {
        today -> "a oggi"
        tomorrow -> "a domani"
        monday -> "a lunedì"
        else -> "al " + d.format(DateTimeFormatter.ofPattern("d MMM", Fmt.it))
    }
}

/** Annulla: fino a 15 passi indietro (spunte e spostamenti), per 24 ore. */
object Undo {
    sealed class Step(val label: String) {
        val at = System.currentTimeMillis()
        class Toggle(label: String, val itemId: String, val taskId: String?, val wasDone: Boolean) : Step(label)
        class MoveTask(label: String, val taskId: String, val due: LocalDate?, val time: LocalTime?) : Step(label)
        class MoveEvent(label: String, val eventId: Long, val start: Long, val end: Long) : Step(label)
    }
    private val stack = ArrayDeque<Step>()
    val count = MutableStateFlow(0)

    fun push(s: Step) {
        stack.addLast(s)
        while (stack.size > 15) stack.removeFirst()
        count.value = stack.size
    }

    fun undo(ctx: Context) {
        val limit = System.currentTimeMillis() - 24 * 3600_000L
        while (stack.isNotEmpty() && stack.first().at < limit) stack.removeFirst()
        val s = stack.removeLastOrNull() ?: run { count.value = 0; return }
        count.value = stack.size
        when (s) {
            is Step.Toggle -> if (s.taskId != null) Store.task(s.taskId)?.let {
                Store.upsert(it.copy(done = s.wasDone, completedAt = if (s.wasDone) System.currentTimeMillis() else null))
            } else Store.setEventDone(s.itemId, s.wasDone)
            is Step.MoveTask -> Store.task(s.taskId)?.let { Store.upsert(it.copy(due = s.due, time = s.time)) }
            is Step.MoveEvent -> {
                val v = ContentValues().apply {
                    put(CalendarContract.Events.DTSTART, s.start); put(CalendarContract.Events.DTEND, s.end)
                }
                runCatching { ctx.contentResolver.update(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, s.eventId), v, null, null) }
                Store.bump()
            }
        }
        Feedback.ok("Annullato: ${s.label}")
    }
}

/** Funzioni "firma" di WILCO: si accendono e si spengono da Impostazioni → Funzioni WILCO. */
enum class Features(val key: String, val title: String, val subtitle: String, val default: Boolean) {
    BRIEFING("brief.on", "Briefing", "La giornata in un colpo d'occhio: impegni, scadenze, conflitti", true),
    DEBRIEF("debrief.on", "Debriefing", "A fine giornata, in 60 secondi: per ogni cosa rimasta fatto, domani o delega", true),
    WILCO_BUTTON("feat.wilcoButton", "Pulsante WILCO", "Qualcuno ti chiede una cosa: la accetti, scegli entro quando e gli mandi \"ricevuto\"", true),
    CHECKLISTS("feat.checklists", "Check-list dentro gli impegni", "Prima, durante e dopo: le azioni del dopo diventano impegni", true),
    AUTO_FOLLOW_UP("feat.autoFollowUp", "Solleciti automatici delle deleghe", "Le cose delegate si risollecitano da sole finché non arrivano", false),
    FUEL("feat.fuel", "Carburante della giornata", "Quante ore della giornata sono già occupate, in cima a ogni giorno", false),
    WEEKLY("feat.weeklyPDF", "Revisione settimanale", "Il venerdì: chiusi, slittati, cronici. Anche in PDF da tenere o inviare", false),
    TICK_SOUND("feat.tickSound", "Suono di spunta", "Un piccolo click quando spunti", true),
    DAY_DONE("feat.dayDone", "Festa a giornata completata", "Un'animazione quando spunti l'ultima cosa di oggi", true);

    var on: Boolean
        get() = Store.bool(key, default)
        set(v) { Store.setBool(key, v) }

    enum class Profile(val title: String, val subtitle: String, val features: Set<Features>) {
        FULL("Vita a 2000", "Lavoro e famiglia intensi: tutto acceso.", Features.entries.toSet()),
        MANAGER("Lavoro e team", "Briefing e debriefing, deleghe con solleciti, check-list riunioni, revisione settimanale",
            Features.entries.toSet()),
        PERSONAL("Famiglia e vita personale", "Briefing del mattino, check-list, spunte con suono e festa a fine giornata",
            setOf(BRIEFING, CHECKLISTS, TICK_SOUND, DAY_DONE)),
        ESSENTIAL("Solo l'essenziale", "Calendario, spunte e widget. Accendi le funzioni quando vuoi", setOf(TICK_SOUND)),
    }

    companion object {
        val profileChosen: Boolean get() = Store.str("feat.profile").isNotEmpty()
        fun apply(p: Profile) {
            entries.forEach { it.on = it in p.features }
            Store.setStr("feat.profile", p.name)
        }
        /** giorni tra un sollecito automatico e l'altro */
        var followUpDays: Int
            get() = Store.int("feat.followUpDays", 3)
            set(v) { Store.setInt("feat.followUpDays", v) }
        /** quanti giorni indietro restano gli eventi non spuntati */
        var backlogDays: Int
            get() = Store.int("backlog.days", 7)
            set(v) { Store.setInt("backlog.days", v) }
    }
}

/** Le 3 priorità del giorno ★ */
object Priorities {
    private fun key(d: LocalDate) = "prio.$d"
    fun of(d: LocalDate): List<String> = Store.str(key(d)).split("|").filter { it.isNotEmpty() }
    fun has(item: AgendaItem) = item.id in of(item.day)
    /** false se ce ne sono già 3 */
    fun toggle(item: AgendaItem): Boolean {
        val l = of(item.day).toMutableList()
        if (item.id in l) l.remove(item.id) else { if (l.size >= 3) return false; l += item.id }
        Store.setStr(key(item.day), l.joinToString("|"))
        return true
    }
}

/** Quante volte un impegno è stato rimandato (≥ 3 = cronico). */
object Slips {
    fun base(item: AgendaItem): String = item.taskId?.let { "task:$it" } ?: "ev:${item.eventId}"
    fun count(item: AgendaItem) = Store.int("slip." + base(item), 0)
    fun add(item: AgendaItem) {
        Store.prefs.edit().putInt("slip." + base(item), count(item) + 1)
            .putLong("slipAt." + base(item), System.currentTimeMillis()).apply()
    }
    fun reset(item: AgendaItem) { Store.prefs.edit().remove("slip." + base(item)).apply() }
    fun movedSince(item: AgendaItem, since: Long) = Store.prefs.getLong("slipAt." + base(item), 0) >= since
}

/** Check-list di un impegno: prima, durante, dopo. */
object Checklists {
    enum class Phase(val label: String) { BEFORE("Prima"), DURING("Durante"), AFTER("Dopo (azioni)") }
    data class Entry(val id: String = java.util.UUID.randomUUID().toString(), val text: String, val phase: Phase, val done: Boolean = false)

    private fun key(item: AgendaItem) = "chk." + Slips.base(item)

    fun load(item: AgendaItem): List<Entry> {
        val a = runCatching { JSONArray(Store.str(key(item), "[]")) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            Entry(o.getString("id"), o.optString("text"), runCatching { Phase.valueOf(o.optString("phase")) }.getOrDefault(Phase.BEFORE), o.optBoolean("done"))
        }
    }

    fun save(item: AgendaItem, list: List<Entry>) {
        val a = JSONArray()
        list.forEach { e -> a.put(JSONObject().put("id", e.id).put("text", e.text).put("phase", e.phase.name).put("done", e.done)) }
        Store.setStr(key(item), a.toString())
    }

    val meetingTemplate: List<Entry>
        get() = listOf(
            Entry(text = "Ordine del giorno pronto", phase = Phase.BEFORE),
            Entry(text = "Documenti da portare", phase = Phase.BEFORE),
            Entry(text = "Decisioni prese", phase = Phase.DURING),
            Entry(text = "Chi fa cosa, entro quando", phase = Phase.AFTER),
        )
}

/** Carburante della giornata: minuti occupati tra le 8 e le 19 (sovrapposizioni contate una volta). */
object DayFuel {
    const val START = 8
    const val END = 19
    val available = (END - START) * 60

    fun busy(items: List<AgendaItem>, day: LocalDate): Int {
        val a = day.atTime(START, 0); val b = day.atTime(END, 0)
        val iv = items.filter { it.hasTime && !it.allDay && it.day == day }
            .map { maxOf(it.start, a) to minOf(it.end, b) }.filter { it.first < it.second }.sortedBy { it.first }
        var total = 0L
        var cur: kotlin.Pair<java.time.LocalDateTime, java.time.LocalDateTime>? = null
        for (x in iv) {
            val c = cur
            if (c != null && x.first <= c.second) cur = c.first to maxOf(c.second, x.second)
            else { if (c != null) total += java.time.Duration.between(c.first, c.second).toMinutes(); cur = x }
        }
        cur?.let { total += java.time.Duration.between(it.first, it.second).toMinutes() }
        return total.toInt()
    }

    fun label(m: Int) = when {
        m % 60 == 0 -> "${m / 60} h"
        m < 60 -> "$m'"
        else -> "${m / 60} h ${m % 60}'"
    }
}

/** "Scrivi a Mirko", "Chiama Rossi", "Sollecita Rossi": il nome della persona da contattare. */
object ContactAction {
    private val rx = Regex("^(scrivi|scrivere|chiama|chiamare|telefona|telefonare|sollecita|sollecitare|messaggio)\\s+(?:a\\s+|al\\s+|alla\\s+)?(.+)$", RegexOption.IGNORE_CASE)
    fun person(title: String): String? = rx.find(title.trim())?.groupValues?.get(2)?.split(" per ", " su ", " di ", " - ", " – ")?.first()?.trim()?.takeIf { it.isNotEmpty() }
}

/** I link fissi delle tue riunioni (stanza personale di Zoom, Meet, Teams…): li salvi una volta, li metti con un tocco. */
object MeetingLinks {
    val kinds = listOf("Zoom", "Google Meet", "Teams", "Altro")
    fun get(kind: String) = Store.str("meet.$kind")
    fun set(kind: String, url: String) = Store.setStr("meet.$kind", url.trim())
    val saved: List<kotlin.Pair<String, String>> get() = kinds.map { it to get(it) }.filter { it.second.startsWith("http") }
    private val rx = Regex("https?://[^\\s<>\"]+")
    /** primo link di videochiamata nel testo */
    fun find(text: String): String? = rx.findAll(text).map { it.value }
        .firstOrNull { Regex("zoom|meet\\.google|teams|webex|whereby|jitsi", RegexOption.IGNORE_CASE).containsMatchIn(it) }
    fun label(url: String): String {
        val h = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull() ?: ""
        return when {
            "zoom" in h -> "Zoom"; "meet.google" in h -> "Google Meet"; "teams" in h -> "Teams"; "webex" in h -> "Webex"
            h.isEmpty() -> "Link"; else -> h
        }
    }
}

/** Dimensione del testo dell'app (e del widget). Medio è quella di partenza. */
enum class TextSize(val label: String, val scale: Float) {
    SMALL("Piccolo", 0.85f), MEDIUM("Medio", 0.92f), LARGE("Grande", 1.0f), XLARGE("Molto grande", 1.15f);

    companion object {
        val flow = kotlinx.coroutines.flow.MutableStateFlow(MEDIUM)
        var current: TextSize
            get() = runCatching { valueOf(Store.str("text.size", "MEDIUM")) }.getOrDefault(MEDIUM).also { flow.value = it }
            set(v) { Store.setStr("text.size", v.name); flow.value = v }
    }
}

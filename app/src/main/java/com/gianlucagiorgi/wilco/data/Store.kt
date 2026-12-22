package com.gianlucagiorgi.wilco.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

/** Tutto resta sul telefono: attività, impostazioni, impegni spuntati. */
object Store {
    private lateinit var p: SharedPreferences
    private val _tasks = MutableStateFlow<List<LocalTask>>(emptyList())
    val tasks: StateFlow<List<LocalTask>> = _tasks
    /** cambia a ogni modifica: le schermate ricaricano */
    val version = MutableStateFlow(0)

    /** chiamato quando una scadenza condivisa cambia (WILCO Link la manda all'altro telefono) */
    var onDueChange: ((LocalTask) -> Unit)? = null
    var applyingRemote = false

    fun init(ctx: Context) {
        p = ctx.getSharedPreferences("wilco", Context.MODE_PRIVATE)
        _tasks.value = loadTasks()
        TitleStyle.upper = bool("title.upper", true)
    }
    val prefs: SharedPreferences get() = p

    // MARK: attività
    fun task(id: String) = _tasks.value.firstOrNull { it.id == id }

    fun upsert(t: LocalTask) {
        val old = task(t.id)
        val list = _tasks.value.filter { it.id != t.id } + t
        _tasks.value = list
        saveTasks(list)
        bump()
        if (!applyingRemote && old != null && old.due != t.due) onDueChange?.invoke(t)
    }
    fun remove(id: String) {
        val list = _tasks.value.filter { it.id != id }
        _tasks.value = list; saveTasks(list); bump()
    }
    fun bump() { version.value = version.value + 1 }

    private fun saveTasks(list: List<LocalTask>) {
        val a = JSONArray()
        list.forEach { t ->
            a.put(JSONObject().apply {
                put("id", t.id); put("title", t.title)
                t.due?.let { put("due", it.toString()) }
                t.time?.let { put("time", it.toString()) }
                put("done", t.done)
                t.completedAt?.let { put("completedAt", it) }
                t.notes?.let { put("notes", it) }
                t.person?.let { put("person", it) }
                t.followUp?.let { put("followUp", it.toString()) }
                put("deadline", t.deadline)
                put("warn", JSONArray(t.warnDays))
                put("createdAt", t.createdAt)
                t.askKind?.let { put("askKind", it) }
                t.durationMin?.let { put("durationMin", it) }
            })
        }
        p.edit().putString("tasks", a.toString()).apply()
    }
    private fun loadTasks(): List<LocalTask> {
        val a = runCatching { JSONArray(p.getString("tasks", "[]")) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            LocalTask(
                id = o.getString("id"), title = o.optString("title"),
                due = o.optString("due").takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
                time = o.optString("time").takeIf { it.isNotEmpty() }?.let(LocalTime::parse),
                done = o.optBoolean("done"),
                completedAt = if (o.has("completedAt")) o.getLong("completedAt") else null,
                notes = o.optString("notes").takeIf { it.isNotEmpty() },
                person = o.optString("person").takeIf { it.isNotEmpty() },
                followUp = o.optString("followUp").takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
                deadline = o.optBoolean("deadline"),
                warnDays = o.optJSONArray("warn")?.let { w -> (0 until w.length()).map { w.getInt(it) } } ?: listOf(7, 1),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                askKind = o.optString("askKind").takeIf { it.isNotEmpty() },
                durationMin = if (o.has("durationMin")) o.getInt("durationMin") else null,
            )
        }
    }

    // MARK: eventi di calendario spuntati (il calendario non ha "fatto": lo ricorda WILCO)
    fun isEventDone(key: String) = p.getStringSet("doneEvents", emptySet())!!.contains(key)
    fun setEventDone(key: String, done: Boolean) {
        val s = p.getStringSet("doneEvents", emptySet())!!.toMutableSet()
        if (done) s.add(key) else s.remove(key)
        p.edit().putStringSet("doneEvents", s).apply(); bump()
    }

    // MARK: impostazioni semplici
    fun bool(k: String, def: Boolean = false) = p.getBoolean(k, def)
    fun setBool(k: String, v: Boolean) { p.edit().putBoolean(k, v).apply(); bump() }
    fun str(k: String, def: String = "") = p.getString(k, def) ?: def
    fun setStr(k: String, v: String) { p.edit().putString(k, v).apply(); bump() }
    fun int(k: String, def: Int) = p.getInt(k, def)
    fun long(k: String, def: Long = 0) = p.getLong(k, def)
    fun setLong(k: String, v: Long) { p.edit().putLong(k, v).apply() }
    fun setInt(k: String, v: Int) { p.edit().putInt(k, v).apply(); bump() }

    /** calendari nascosti (id) */
    var hiddenCalendars: Set<String>
        get() = p.getStringSet("hiddenCals", emptySet())!!
        set(v) { p.edit().putStringSet("hiddenCals", v).apply(); bump() }

    fun wipe() { p.edit().clear().apply(); _tasks.value = emptyList(); bump() }
}

object Settings {
    var briefingOn: Boolean
        get() = Store.bool("brief.on", true)
        set(v) { Store.setBool("brief.on", v) }
    var briefingMin: Int
        get() = Store.int("brief.min", 8 * 60 + 15)
        set(v) { Store.setInt("brief.min", v) }
    var debriefOn: Boolean
        get() = Store.bool("debrief.on", true)
        set(v) { Store.setBool("debrief.on", v) }
    var debriefMin: Int
        get() = Store.int("debrief.min", 22 * 60 + 30)
        set(v) { Store.setInt("debrief.min", v) }
    var tomorrowFrom: Int
        get() = Store.int("brief.tomorrowFrom", 14)
        set(v) { Store.setInt("brief.tomorrowFrom", v) }
    var weeklyOn: Boolean
        get() = Store.bool("weekly.on", true)
        set(v) { Store.setBool("weekly.on", v) }
    var aiConsent: Boolean
        get() = Store.bool("ai.consent", false)
        set(v) { Store.setBool("ai.consent", v) }
    var myName: String
        get() = Store.str("link.myName")
        set(v) { Store.setStr("link.myName", v) }
    var onboarded: Boolean
        get() = Store.bool("onboarded", false)
        set(v) { Store.setBool("onboarded", v) }
    var upperTitles: Boolean
        get() = Store.bool("title.upper", true)
        set(v) { Store.setBool("title.upper", v); TitleStyle.upper = v }
}

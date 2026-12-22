package com.gianlucagiorgi.wilco.link

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.util.Base64
import com.gianlucagiorgi.wilco.BuildConfig
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.LocalTask
import com.gianlucagiorgi.wilco.data.Settings
import com.gianlucagiorgi.wilco.data.Store
import com.gianlucagiorgi.wilco.notify.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bouncycastle.math.ec.rfc7748.X25519
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * WILCO Link: deleghe da telefono a telefono, compatibile al bit con l'app iPhone.
 * - busta = AES-256-GCM, formato "combined" di CryptoKit: nonce(12) | cifrato | tag(16), in base64url senza "="
 * - payload JSON come Swift: le date sono secondi dal 1/1/2001 (JSONEncoder di default)
 * - collegamento diretto: X25519 + HKDF-SHA256 (salt "wilco", info vuota, 32 byte)
 * - impronta del numero: SHA-256 di "wilco-ph-v1|<cifre con prefisso>" in esadecimale
 */
object WilcoLink {
    data class Pair(val id: String, val key: String, var name: String)
    data class Invite(val id: String, val key: String, val name: String, val taskID: String)
    data class Received(val pair: String, val remoteID: String)
    data class Found(val name: String, val hash: String, val pub: String)
    /**
     * Messaggio cifrato, campi uguali all'iPhone. `due`: giorno (a mezzanotte); `start`: istante esatto (stesso campo
     * "due" del JSON, usato quando conta l'ora). I campi che non conosciamo vengono ignorati.
     */
    data class Payload(
        val t: String, val id: String, val title: String? = null, val due: LocalDate? = null,
        val from: String? = null, val notes: String? = null, val files: List<Pair2>? = null,
        val start: Double? = null, val end: Double? = null, val allDay: Boolean? = null,
        val place: String? = null, val link: String? = null,
        /** richiesta: "deadline" / "event"; impegno in copia: "update"; risposta "evr": "ok" / "no" / "alt" */
        val kind: String? = null,
        val warn: List<Int>? = null,
        /** impegno condiviso: "event" o "task" */
        val what: String? = null,
    )
    /** impegno ricevuto in copia da un altro utente WILCO, in attesa di risposta */
    data class SharedEvent(
        val id: String, val from: String, val title: String, val start: Long, val end: Long?,
        val allDay: Boolean, val place: String?, val link: String?,
        val update: Boolean = false, val what: String? = null,
    )
    /** risposta a un impegno che ho mandato io: accettato, rifiutato o altro orario proposto */
    data class EventReply(
        val id: String, val from: String, val title: String, val kind: String, val alt: Long?, val note: String?,
        val ref: String, val at: Long,
    )
    /** impegno che ho mandato in copia a qualcuno, con il suo stato: wait, ok, no, alt */
    data class SentCopy(val ref: String, val source: String, val to: String, val title: String, val start: Long, val state: String, val at: Long)
    /** voce dello Storico di In & Out */
    data class LogEntry(val at: Long, val kind: String, val title: String, val detail: String)
    /** allegato: nome + id del blob cifrato sul server */
    data class Pair2(val name: String, val blob: String)

    private const val SWIFT_EPOCH = 978_307_200L   // 2001-01-01T00:00:00Z
    private val rnd = SecureRandom()
    private lateinit var app: Context
    private val io = CoroutineScope(Dispatchers.IO)

    val base: String get() = BuildConfig.SERVER_URL.trimEnd('/')

    fun init(ctx: Context) {
        app = ctx.applicationContext
        Store.onDueChange = { t -> io.launch { dueChanged(t) } }
    }

    // MARK: base64url
    fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    fun unb64(s: String): ByteArray? = runCatching { Base64.decode(s, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP) }.getOrNull()
    private fun random(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }

    // MARK: stato locale (JSON nelle preferenze)
    private fun arr(k: String) = runCatching { JSONArray(Store.str(k, "[]")) }.getOrDefault(JSONArray())
    private fun obj(k: String) = runCatching { JSONObject(Store.str(k, "{}")) }.getOrDefault(JSONObject())

    var pairs: List<Pair>
        get() = arr("link.pairs").let { a -> (0 until a.length()).map { a.getJSONObject(it).run { Pair(getString("id"), getString("key"), optString("name")) } } }
        set(v) = Store.setStr("link.pairs", JSONArray(v.map { JSONObject().put("id", it.id).put("key", it.key).put("name", it.name) }).toString())
    var invites: List<Invite>
        get() = arr("link.invites").let { a -> (0 until a.length()).map { a.getJSONObject(it).run { Invite(getString("id"), getString("key"), optString("name"), getString("taskID")) } } }
        set(v) = Store.setStr("link.invites", JSONArray(v.map { JSONObject().put("id", it.id).put("key", it.key).put("name", it.name).put("taskID", it.taskID) }).toString())
    var received: Map<String, Received>
        get() = obj("link.received").let { o -> o.keys().asSequence().associateWith { k -> o.getJSONObject(k).run { Received(getString("pair"), getString("remoteID")) } } }
        set(v) = Store.setStr("link.received", JSONObject().apply { v.forEach { (k, r) -> put(k, JSONObject().put("pair", r.pair).put("remoteID", r.remoteID)) } }.toString())
    /** deleghe mandate: id attività → coppia (o "invite:<id>") */
    var sent: Map<String, String>
        get() = obj("link.sent").let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
        set(v) = Store.setStr("link.sent", JSONObject(v).toString())
    var onWilco: List<Found>
        get() = arr("link.onwilco").let { a -> (0 until a.length()).map { a.getJSONObject(it).run { Found(getString("name"), getString("hash"), getString("pub")) } } }
        set(v) = Store.setStr("link.onwilco", JSONArray(v.map { JSONObject().put("name", it.name).put("hash", it.hash).put("pub", it.pub) }).toString())
    var acked: Map<String, LocalDate>
        get() = obj("link.acked").let { o -> o.keys().asSequence().associateWith { LocalDate.parse(o.getString(it)) } }
        set(v) = Store.setStr("link.acked", JSONObject(v.mapValues { it.value.toString() }).toString())
    var discoverable: Boolean
        get() = Store.bool("link.discoverable")
        set(v) = Store.setBool("link.discoverable", v)
    var findContacts: Boolean
        get() = Store.bool("link.findContacts")
        set(v) = Store.setBool("link.findContacts", v)
    var myPhone: String
        get() = Store.str("link.myPhone")
        set(v) = Store.setStr("link.myPhone", v)

    fun pair(person: String?): Pair? = person?.takeIf { it.isNotBlank() }?.let { p -> match(p, pairs) { it.name } }

    /** "Bianca" e "Bianca Ferrarese" sono la stessa persona (se non ci sono dubbi) */
    fun <T> match(person: String, list: List<T>, name: (T) -> String): T? {
        val p = person.lowercase().trim()
        list.firstOrNull { name(it).lowercase() == p }?.let { return it }
        val words = p.split(" ").filter { it.isNotEmpty() }.toSet()
        val near = list.filter { n ->
            val w = name(n).lowercase().split(" ").filter { it.isNotEmpty() }.toSet()
            w.isNotEmpty() && (words.containsAll(w) || w.containsAll(words))
        }
        return near.singleOrNull()
    }

    /** persone con WILCO (già collegate o trovate in rubrica) */
    val people: List<String>
        get() = (pairs.map { it.name } + onWilco.map { it.name }).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.sorted()

    /** impegni ricevuti in copia, da inserire */
    var events: List<SharedEvent>
        get() = arr("link.events").let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.run {
            SharedEvent(getString("id"), optString("from"), optString("title"), getLong("start"),
                if (has("end")) getLong("end") else null, optBoolean("allDay"),
                optString("place").ifEmpty { null }, optString("link").ifEmpty { null },
                update = optBoolean("update"), what = optString("what").ifEmpty { null })
        } } }
        set(v) = Store.setStr("link.events", JSONArray(v.map { e -> JSONObject().put("id", e.id).put("from", e.from).put("title", e.title)
            .put("start", e.start).apply { e.end?.let { put("end", it) } }.put("allDay", e.allDay)
            .apply { e.place?.let { put("place", it) }; e.link?.let { put("link", it) }; put("update", e.update); e.what?.let { put("what", it) } } }).toString())
    // MARK: stato di In & Out (come sull'iPhone)
    private fun setOf(k: String) = arr(k).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
    private fun putSet(k: String, v: Set<String>) = Store.setStr(k, JSONArray(v.toList()).toString())
    private fun longMap(k: String) = obj(k).let { o -> o.keys().asSequence().associateWith { o.getLong(it) } }
    private fun putLongMap(k: String, v: Map<String, Long>) = Store.setStr(k, JSONObject(v).toString())

    /** richieste ricevute in attesa del mio WILCO (o rifiuto): fuori dall'agenda */
    var pending: Set<String> get() = setOf("link.pending"); set(v) = putSet("link.pending", v)
    fun isPending(id: String) = id in pending
    /** richieste ricevute che ho accettato (id → quando) */
    var accepted: Map<String, Long> get() = longMap("link.accepted"); set(v) = putLongMap("link.accepted", v)
    /** richieste che ho mandato e l'altro ha rifiutato (id → quando) */
    var declined: Map<String, Long> get() = longMap("link.declined"); set(v) = putLongMap("link.declined", v)
    /** rifiuti arrivati e non ancora visti */
    var declinedUnseen: Set<String> get() = setOf("link.declinedUnseen"); set(v) = putSet("link.declinedUnseen", v)
    /** richieste ricevute che ho rifiutato io */
    var declinedByMe: Map<String, Long> get() = longMap("link.declinedByMe"); set(v) = putLongMap("link.declinedByMe", v)
    /** impegni ricevuti inseriti nel calendario: id copia → id evento (una modifica aggiorna quello) */
    var inserted: Map<String, Long> get() = longMap("link.inserted"); set(v) = putLongMap("link.inserted", v)
    /** impegni ricevuti tenuti solo in WILCO: id copia → id attività */
    var got: Map<String, String>
        get() = obj("link.got").let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
        set(v) = Store.setStr("link.got", JSONObject(v).toString())
    /** orario che ho proposto io per un impegno ricevuto: se l'altro lo accetta, l'impegno entra da solo */
    var myAlt: Map<String, Long> get() = longMap("link.myalt"); set(v) = putLongMap("link.myalt", v)

    var replies: List<EventReply>
        get() = arr("link.replies").let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.run {
            EventReply(getString("id"), optString("from"), optString("title"), optString("kind"),
                if (has("alt")) getLong("alt") else null, optString("note").ifEmpty { null }, optString("ref"), optLong("at"))
        } } }
        set(v) = Store.setStr("link.replies", JSONArray(v.map { r -> JSONObject().put("id", r.id).put("from", r.from).put("title", r.title)
            .put("kind", r.kind).apply { r.alt?.let { put("alt", it) }; r.note?.let { put("note", it) } }.put("ref", r.ref).put("at", r.at) }).toString())

    var copies: List<SentCopy>
        get() = arr("link.copies").let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.run {
            SentCopy(getString("ref"), optString("source"), optString("to"), optString("title"), optLong("start"), optString("state"), optLong("at"))
        } } }
        set(v) = Store.setStr("link.copies", JSONArray(v.map { c -> JSONObject().put("ref", c.ref).put("source", c.source).put("to", c.to)
            .put("title", c.title).put("start", c.start).put("state", c.state).put("at", c.at) }).toString())

    /** Storico: tutto quello che è partito e arrivato (non si cancella da solo) */
    var log: List<LogEntry>
        get() = arr("link.log").let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.run {
            LogEntry(optLong("at"), optString("kind"), optString("title"), optString("detail"))
        } } }
        set(v) = Store.setStr("link.log", JSONArray(v.map { e -> JSONObject().put("at", e.at).put("kind", e.kind).put("title", e.title).put("detail", e.detail) }).toString())
    fun addLog(kind: String, title: String, detail: String) { log = log + LogEntry(System.currentTimeMillis(), kind, title, detail) }

    /** avviso sul telefono + riga nello Storico */
    private fun notify(title: String, body: String, kind: String = "received") {
        addLog(kind, title, body)
        Notifier.show(app, title, body, "inbox")
    }

    fun isReceived(id: String) = received.containsKey(id)
    fun viaWilco(id: String) = sent.containsKey(id)
    fun isOnWilco(name: String?) = name?.takeIf { it.isNotBlank() }?.let { n -> pair(n) != null || match(n, onWilco) { it.name } != null } ?: false
    fun requestedBy(t: LocalTask) = received[t.id]?.let { r -> pairs.firstOrNull { it.id == r.pair }?.name }

    // MARK: identità del telefono
    private val deviceID: String
        get() = Store.str("link.device").ifEmpty { java.util.UUID.randomUUID().toString().uppercase().also { Store.setStr("link.device", it) } }
    private val secret: String
        get() = Store.str("link.secret").ifEmpty { b64(random(32)).also { Store.setStr("link.secret", it) } }
    private fun auth() = JSONObject().put("device", deviceID).put("secret", secret)
    val aiDevice: String get() = deviceID

    suspend fun register(token: String? = null) {
        if (token != null) Store.setStr("link.token", token)
        call("device", auth().put("token", token ?: Store.str("link.token")).put("platform", "android").put("sandbox", false))
    }

    // MARK: cifratura
    fun sealBytes(d: ByteArray, key: String): String? = runCatching {
        val nonce = random(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(unb64(key)!!, "AES"), GCMParameterSpec(128, nonce))
        b64(nonce + c.doFinal(d))
    }.getOrNull()

    fun openBytes(box: String, key: String): ByteArray? = runCatching {
        val all = unb64(box)!!
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(unb64(key)!!, "AES"), GCMParameterSpec(128, all.copyOfRange(0, 12)))
        c.doFinal(all.copyOfRange(12, all.size))
    }.getOrNull()

    private fun swiftDate(d: LocalDate): Double =
        (d.atStartOfDay(ZoneId.systemDefault()).toEpochSecond() - SWIFT_EPOCH).toDouble()
    private fun fromSwift(v: Double): LocalDate =
        Instant.ofEpochSecond((v + SWIFT_EPOCH).toLong()).atZone(ZoneId.systemDefault()).toLocalDate()

    /** istante ↔ secondi dal 1/1/2001 (come Swift) */
    fun sw(t: java.time.LocalDateTime): Double = (t.atZone(ZoneId.systemDefault()).toEpochSecond() - SWIFT_EPOCH).toDouble()
    fun fromSw(v: Double): java.time.LocalDateTime = Instant.ofEpochSecond((v + SWIFT_EPOCH).toLong()).atZone(ZoneId.systemDefault()).toLocalDateTime()
    private fun swMillis(v: Double): Long = ((v + SWIFT_EPOCH) * 1000).toLong()
    fun dmyTime(ms: Long, allDay: Boolean): String {
        val dt = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDateTime()
        return dt.toLocalDate().format(Fmt.dmy) + if (allDay) "" else " alle " + dt.toLocalTime().format(Fmt.time)
    }

    fun encode(p: Payload): ByteArray = JSONObject().apply {
        put("t", p.t); put("id", p.id)
        p.title?.let { put("title", it) }; p.due?.let { put("due", swiftDate(it)) }
        p.from?.let { put("from", it) }; p.notes?.let { put("notes", it) }
        p.files?.let { f -> put("files", JSONArray(f.map { JSONObject().put("name", it.name).put("blob", it.blob) })) }
        p.start?.let { put("due", it) }   // per "evt" la data è l'inizio esatto
        p.end?.let { put("end", it) }; p.allDay?.let { put("allDay", it) }
        p.place?.let { put("place", it) }; p.link?.let { put("link", it) }
        p.kind?.let { put("kind", it) }; p.warn?.let { put("warn", JSONArray(it)) }; p.what?.let { put("what", it) }
    }.toString().toByteArray()

    fun decode(b: ByteArray): Payload? = runCatching {
        val o = JSONObject(String(b))
        Payload(
            t = o.getString("t"), id = o.getString("id"),
            title = o.optString("title").takeIf { o.has("title") },
            due = if (o.has("due") && !o.isNull("due")) fromSwift(o.getDouble("due")) else null,
            from = o.optString("from").takeIf { o.has("from") },
            notes = o.optString("notes").takeIf { o.has("notes") },
            files = o.optJSONArray("files")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).run { Pair2(getString("name"), getString("blob")) } } },
            start = if (o.has("due") && !o.isNull("due")) o.getDouble("due") else null,
            end = if (o.has("end") && !o.isNull("end")) o.getDouble("end") else null,
            allDay = if (o.has("allDay")) o.optBoolean("allDay") else null,
            place = o.optString("place").takeIf { o.has("place") && !o.isNull("place") },
            link = o.optString("link").takeIf { o.has("link") && !o.isNull("link") },
            kind = o.optString("kind").takeIf { o.has("kind") && !o.isNull("kind") },
            warn = o.optJSONArray("warn")?.let { w -> (0 until w.length()).map { w.getInt(it) } },
            what = o.optString("what").takeIf { o.has("what") && !o.isNull("what") },
        )
    }.getOrNull()

    private fun seal(p: Payload, key: String) = sealBytes(encode(p), key)
    private fun open(box: String, key: String) = openBytes(box, key)?.let(::decode)

    // MARK: rete
    suspend fun call(op: String, body: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$base/v1/link/$op").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) null else JSONObject(c.inputStream.bufferedReader().readText())
        }.getOrNull()
    }

    // MARK: X25519 (collegamenti diretti)
    private val kxPriv: ByteArray
        get() = unb64(Store.str("link.kx"))?.takeIf { it.size == 32 } ?: random(32).also { Store.setStr("link.kx", b64(it)) }
    val myPub: String
        get() = ByteArray(32).also { X25519.scalarMultBase(kxPriv, 0, it, 0) }.let(::b64)

    fun sharedKey(pub: String): String? {
        val other = unb64(pub)?.takeIf { it.size == 32 } ?: return null
        val shared = ByteArray(32)
        if (!X25519.calculateAgreement(kxPriv, 0, other, 0, shared, 0)) return null
        return b64(hkdf(shared, "wilco".toByteArray(), ByteArray(0), 32))
    }
    private fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, len: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        var t = ByteArray(0); val out = java.io.ByteArrayOutputStream(); var i = 1
        while (out.size() < len) { mac.update(t); mac.update(info); mac.update(i.toByte()); t = mac.doFinal(); out.write(t); i++ }
        return out.toByteArray().copyOf(len)
    }

    /** numero in forma unica (+39…) → impronta; il server non vede mai il numero */
    fun phoneHash(raw: String): String? {
        val t = raw.trim()
        var digits = t.filter { it.isDigit() }
        if (t.startsWith("00")) digits = digits.drop(2)
        else if (!t.startsWith("+")) {
            val cc = "39"
            if (!digits.startsWith(cc) || digits.length <= 10) digits = cc + digits
        }
        if (digits.length < 8) return null
        return MessageDigest.getInstance("SHA-256").digest(("wilco-ph-v1|$digits").toByteArray()).joinToString("") { "%02x".format(it) }
    }

    // MARK: invio
    sealed class SendResult { object Sent : SendResult(); data class InviteLink(val url: String) : SendResult(); object Failed : SendResult() }

    private suspend fun extras(t: LocalTask, key: String): Pair3 {
        val files = Attachments.list(app, t.id).mapNotNull { f ->
            if (f.length() > 15_000_000) return@mapNotNull null
            val box = sealBytes(f.readBytes(), key) ?: return@mapNotNull null
            val r = call("blob-put", auth().put("box", box)) ?: return@mapNotNull null
            Pair2(f.name, r.getString("id"))
        }
        return Pair3(t.notes?.trim()?.ifEmpty { null }, files.ifEmpty { null })
    }
    private data class Pair3(val notes: String?, val files: List<Pair2>?)

    /** data della richiesta: con l'ora per impegni e scadenze a un'ora precisa */
    private fun dueRaw(t: LocalTask): Double? = t.due?.let { d -> sw(d.atTime(t.time ?: java.time.LocalTime.MIDNIGHT)) }

    suspend fun delegate(t: LocalTask): SendResult {
        register()
        var p = Payload("deleg", t.id, t.title, t.due, Settings.myName, start = dueRaw(t), kind = t.askKind,
            warn = if (t.askKind == "deadline") t.warnDays else null)
        if (t.askKind == "event" && t.due != null && t.time != null) {
            val s0 = t.due.atTime(t.time)
            p = p.copy(end = sw(s0.plusMinutes((t.durationMin ?: 60).toLong())), allDay = false)
        }
        if (t.askKind == "deadline" && t.time != null) p = p.copy(allDay = false)   // scadenza a un'ora precisa
        val known = pair(t.person) ?: directPair(t.person)
        if (known != null) {
            val ex = extras(t, known.key); p = p.copy(notes = ex.notes, files = ex.files)
            val box = seal(p, known.key) ?: return SendResult.Failed
            call("send", auth().put("pair", known.id).put("kind", "deleg").put("box", box)) ?: return SendResult.Failed
            sent = sent + (t.id to known.id)
            invites = invites.filter { it.taskID != t.id }
            addLog("sent", "Chiesto a ${t.person}", "«${t.title}»" + (t.due?.let { " · entro il " + it.format(Fmt.dmy) } ?: ""))
            return SendResult.Sent
        }
        val key = b64(random(32))
        val ex = extras(t, key); p = p.copy(notes = ex.notes, files = ex.files)
        val box = seal(p, key) ?: return SendResult.Failed
        val res = call("invite", auth().put("box", box)) ?: return SendResult.Failed
        val id = res.getString("id")
        invites = invites + Invite(id, key, t.person ?: "", t.id)
        sent = sent + (t.id to "invite:$id")
        addLog("sent", "Chiesto a ${t.person}", "«${t.title}» · con un link")
        return SendResult.InviteLink(res.getString("url") + "#k=" + key)
    }

    /** id fisso per lo stesso impegno: così una modifica aggiorna la copia dell'altro invece di farne un'altra */
    fun stableID(i: com.gianlucagiorgi.wilco.data.AgendaItem): String {
        val src = com.gianlucagiorgi.wilco.data.Slips.base(i)
        return "s-" + MessageDigest.getInstance("SHA-256").digest(src.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
    }

    /** Manda la copia di un impegno a chi ha WILCO (o la sua modifica, con update = true). */
    suspend fun sendEvent(i: com.gianlucagiorgi.wilco.data.AgendaItem, to: String, update: Boolean = false,
                          start: java.time.LocalDateTime? = null, end: java.time.LocalDateTime? = null): Boolean {
        register()
        val pair = pair(to) ?: directPair(to) ?: return false
        val s0 = start ?: i.start; val e0 = if (start != null) (end ?: start.plusHours(1)) else i.end
        val ref = stableID(i)
        val p = Payload("evt", ref, i.title, null, Settings.myName,
            start = sw(s0), end = sw(e0), allDay = i.allDay || !i.hasTime, place = i.location,
            link = i.meetingLink, kind = if (update) "update" else null,
            what = if (i.kind == com.gianlucagiorgi.wilco.data.AgendaItem.Kind.TASK) "task" else "event")
        val box = seal(p, pair.key) ?: return false
        val ok = call("send", auth().put("pair", pair.id).put("kind", "evt").put("box", box)) != null
        if (ok) {
            val startMs = s0.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val old = copies.firstOrNull { it.ref == ref && it.to.equals(pair.name, true) }
            val c = SentCopy(ref, com.gianlucagiorgi.wilco.data.Slips.base(i), pair.name.ifEmpty { to }, i.title, startMs,
                if (update) (old?.state ?: "wait") else "wait", System.currentTimeMillis())
            copies = copies.filter { !(it.ref == ref && it.to.equals(c.to, true)) } + c
            if (!update) addLog("sent", "Mandato a ${c.to}", "«${i.title}» · " + dmyTime(startMs, p.allDay == true))
        }
        return ok
    }

    /** a chi ho mandato questo impegno (e non l'ha rifiutato): per «Mandi anche la modifica?» */
    fun sharedWith(i: com.gianlucagiorgi.wilco.data.AgendaItem): List<String> {
        val ref = stableID(i)
        return copies.filter { it.ref == ref && it.state != "no" }.map { it.to }.distinct()
    }

    /** Accetta / Rifiuta / Altro orario per un impegno ricevuto: la risposta torna a chi l'ha mandato */
    suspend fun replyEvent(e: SharedEvent, accepted: Boolean, note: String = "", alt: java.time.LocalDateTime? = null): Boolean {
        val parts = e.id.split(":", limit = 2)
        if (parts.size != 2) return false
        val pair = pairs.firstOrNull { it.id == parts[0] } ?: return false
        val due = alt?.let { sw(it) } ?: ((e.start / 1000.0) - SWIFT_EPOCH)
        val p = Payload("evr", parts[1], e.title, null, Settings.myName, start = due,
            kind = if (alt != null) "alt" else if (accepted) "ok" else "no", what = e.what,
            notes = note.trim().ifEmpty { null })
        if (alt != null) myAlt = myAlt + (e.id to alt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        val box = seal(p, pair.key) ?: return false
        val ok = call("send", auth().put("pair", pair.id).put("kind", if (accepted) "wilco" else "no").put("box", box)) != null
        if (ok) addLog(if (alt != null) "proposed" else if (accepted) "accepted" else "refused",
            (if (alt != null) "Proposto un altro orario a " else if (accepted) "Accettato da " else "Rifiutato a ") + e.from, "«${e.title}»")
        return ok
    }

    /** "Accetta": l'impegno ricevuto va nel calendario predefinito (o resta in WILCO). Se c'era già, lo aggiorna. */
    fun insert(ctx: Context, e: SharedEvent): String {
        events = events.filter { it.id != e.id }
        val start = Instant.ofEpochMilli(e.start).atZone(ZoneId.systemDefault()).toLocalDateTime()
        val end = e.end?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
        // modifica di un impegno già inserito: aggiorno quello
        inserted[e.id]?.let { eid ->
            if (com.gianlucagiorgi.wilco.data.Agenda.eventExists(ctx, eid) &&
                com.gianlucagiorgi.wilco.data.Agenda.updateEvent(ctx, eid, e.title, start, end, e.allDay, e.place)) return "«${e.title}» aggiornato"
        }
        got[e.id]?.let(Store::task)?.let { t ->
            Store.applyingRemote = true
            Store.upsert(t.copy(title = e.title, due = start.toLocalDate(), time = if (e.allDay) null else start.toLocalTime()))
            Store.applyingRemote = false
            return "«${e.title}» aggiornato"
        }
        val cal = com.gianlucagiorgi.wilco.data.Agenda.defaultWritableCalendar(ctx)
        if (cal == null) {
            val t = LocalTask(title = e.title, due = start.toLocalDate(), time = if (e.allDay) null else start.toLocalTime(), notes = "Da ${e.from} via WILCO")
            Store.upsert(t)
            got = got + (e.id to t.id)
            return "«${e.title}» inserito in WILCO"
        }
        val minutes = if (end != null) java.time.Duration.between(start, end).toMinutes().toInt().coerceAtLeast(5) else 60
        val eid = com.gianlucagiorgi.wilco.data.Agenda.addEventId(ctx, cal.first, e.title, start.toLocalDate(),
            if (e.allDay) null else start.toLocalTime(), minutes, e.place, e.link)
        if (eid == null) { events = events + e; return "" }
        inserted = inserted + (e.id to eid)
        return "«${e.title}» inserito in ${cal.second}"
    }

    suspend fun nudge(t: LocalTask): Boolean {
        val p = pair(t.person) ?: return false
        if (sent[t.id] != p.id) return false
        val box = seal(Payload("nudge", t.id, t.title, t.due, Settings.myName), p.key) ?: return false
        val ok = call("send", auth().put("pair", p.id).put("kind", "nudge").put("box", box)) != null
        if (ok) addLog("sent", "Ricordato a ${t.person}", "«${t.title}»")
        return ok
    }

    /** Ho finito (o riaperto) una cosa che mi avevano chiesto: lo dico a chi me l'ha chiesta, con una nota facoltativa */
    fun reportDone(localID: String, done: Boolean, note: String? = null) {
        val r = received[localID] ?: return
        val p = pairs.firstOrNull { it.id == r.pair } ?: return
        val box = seal(Payload(if (done) "done" else "undo", r.remoteID, from = Settings.myName, notes = note?.trim()?.ifEmpty { null }), p.key) ?: return
        io.launch { call("send", auth().put("pair", p.id).put("kind", if (done) "done" else "undo").put("box", box)) }
        if (done) addLog("done", "Fatto e detto a ${p.name}", Store.task(localID)?.title?.let { "«$it»" } ?: "")
    }

    /** WILCO su una richiesta ricevuta: accetto (con la data chiesta o un'altra) e lo dico a chi me l'ha chiesta */
    fun acknowledge(localID: String, due: LocalDate, time: java.time.LocalTime? = null, note: String = ""): Boolean {
        val r = received[localID] ?: return false
        val p = pairs.firstOrNull { it.id == r.pair } ?: return false
        val t0 = Store.task(localID) ?: return false
        val tm = time ?: t0.time
        var t = t0.copy(due = due, time = tm)
        // scadenza accettata: ora sta in Scadenze con i suoi promemoria
        if (t.askKind == "deadline") t = t.copy(deadline = true)
        Store.applyingRemote = true; Store.upsert(t); Store.applyingRemote = false
        accepted = accepted + (localID to System.currentTimeMillis())
        pending = pending - localID
        val box = seal(Payload("wilco", r.remoteID, t.title, due, Settings.myName, notes = note.trim().ifEmpty { null },
            start = sw(due.atTime(tm ?: java.time.LocalTime.MIDNIGHT))), p.key) ?: return false
        io.launch { call("send", auth().put("pair", p.id).put("kind", "wilco").put("box", box)) }
        addLog("accepted", "WILCO a ${p.name}", "«${t.title}» · entro il " + due.format(Fmt.dmy) + (tm?.let { " alle " + it.format(Fmt.time) } ?: ""))
        com.gianlucagiorgi.wilco.notify.Notifier.scheduleAll(app)
        return true
    }

    /** «Rifiuta»: non posso farla. Lo dico a chi me l'ha chiesta e la tolgo dalle cose da fare. */
    fun decline(localID: String, note: String = ""): Boolean {
        val r = received[localID] ?: return false
        val p = pairs.firstOrNull { it.id == r.pair } ?: return false
        val t = Store.task(localID)
        val box = seal(Payload("no", r.remoteID, t?.title, from = Settings.myName, notes = note.trim().ifEmpty { null }), p.key) ?: return false
        io.launch { call("send", auth().put("pair", p.id).put("kind", "no").put("box", box)) }
        declinedByMe = declinedByMe + (localID to System.currentTimeMillis())
        pending = pending - localID
        t?.let { Store.applyingRemote = true; Store.upsert(it.copy(done = true, completedAt = System.currentTimeMillis())); Store.applyingRemote = false }
        addLog("refused", "Rifiutato a ${p.name}", t?.title?.let { "«$it»" } ?: "")
        return true
    }

    private suspend fun dueChanged(t: LocalTask) {
        val target = received[t.id]?.let { r -> pairs.firstOrNull { it.id == r.pair }?.let { it to r.remoteID } }
            ?: sent[t.id]?.let { pid -> pairs.firstOrNull { it.id == pid }?.let { it to t.id } } ?: return
        val box = seal(Payload("due", target.second, t.title, t.due, Settings.myName, start = dueRaw(t)), target.first.key) ?: return
        call("send", auth().put("pair", target.first.id).put("kind", "due").put("box", box))
    }

    suspend fun publishPhone() {
        register()
        val h = if (discoverable) phoneHash(myPhone) ?: "" else ""
        call("phone-set", auth().put("hash", h).put("pub", myPub))
    }

    /** quali contatti hanno WILCO: partono solo impronte */
    suspend fun scanContacts(): Int = withContext(Dispatchers.IO) {
        if (!findContacts) { onWilco = emptyList(); return@withContext 0 }
        register()
        val byHash = HashMap<String, String>()
        runCatching {
            app.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null,
            )?.use { c -> while (c.moveToNext()) { val n = c.getString(0) ?: continue; phoneHash(c.getString(1) ?: "")?.let { byHash[it] = n } } }
        }
        val found = mutableListOf<Found>()
        var failed = false
        byHash.keys.chunked(1500).forEach { chunk ->
            val r = call("phone-find", auth().put("hashes", JSONArray(chunk))) ?: run { failed = true; return@forEach }
            val a = r.optJSONArray("found") ?: return@forEach
            for (i in 0 until a.length()) a.getJSONObject(i).let { f -> byHash[f.getString("hash")]?.let { found += Found(it, f.getString("hash"), f.getString("pub")) } }
        }
        // server non raggiungibile: tengo quelli già trovati
        if (failed) return@withContext onWilco.size
        onWilco = found
        found.size
    }

    private suspend fun directPair(person: String?): Pair? {
        val f = person?.let { match(it, onWilco) { o -> o.name } } ?: return null
        val key = sharedKey(f.pub) ?: return null
        val r = call("pair-direct", auth().put("hash", f.hash).put("pub", myPub)) ?: return null
        val p = Pair(r.getString("pair"), key, f.name)
        pairs = pairs.filter { it.name.lowercase() != f.name.lowercase() } + p
        return p
    }

    // MARK: ricezione
    /** wilco://d/<id>#k=<chiave> oppure https://…/d/<id>#k=<chiave> */
    suspend fun claim(uri: Uri): String {
        val id = uri.path?.trim('/')?.removePrefix("d/")?.takeIf { it.isNotEmpty() } ?: return "Link non valido."
        val frag = uri.fragment ?: return "Link non valido."
        if (!frag.startsWith("k=")) return "Link non valido."
        val key = frag.drop(2)
        register()
        val res = call("claim", auth().put("id", id)) ?: return "Il link è scaduto o è già stato usato."
        val pairID = res.getString("pair")
        val p = open(res.getString("box"), key) ?: return "Il link è scaduto o è già stato usato."
        val name = p.from?.ifBlank { null } ?: "Collega"
        pairs = pairs.filter { it.name.lowercase() != name.lowercase() } + Pair(pairID, key, name)
        accept(p, pairID)
        return "Collegato con $name: da ora le sue richieste arrivano qui, in In & Out."
    }

    /** scarica e applica i messaggi in arrivo (all'apertura, ogni 15 minuti e quando arriva una notifica) */
    @Volatile private var syncing = false
    suspend fun sync() {
        if (Store.str("link.secret").isEmpty() || syncing) return
        syncing = true
        try { syncOnce() } finally { syncing = false }
    }

    private suspend fun syncOnce() {
        // ogni 3 minuti controllo completo, altrimenti basta il segnale "c'è posta" (come l'iPhone, server del 14/12)
        val full = System.currentTimeMillis() - Store.long("link.fullAt") > 180_000
        if (full) Store.setLong("link.fullAt", System.currentTimeMillis())
        val res = call("inbox", auth().put("full", full)) ?: return
        val msgs = res.optJSONArray("messages") ?: return
        if (msgs.length() == 0) return
        val keys = mutableListOf<String>()
        for (i in 0 until msgs.length()) {
            val m = msgs.getJSONObject(i)
            val mk = m.optString("key").ifEmpty { null }
            mk?.let { keys += it }
            val kind = m.optString("kind"); val pairID = m.optString("pair")
            if (kind == "accepted") {
                val inv = invites.firstOrNull { it.id == m.optString("invite") } ?: continue
                pairs = pairs.filter { it.id != pairID && (inv.name.isEmpty() || it.name.lowercase() != inv.name.lowercase()) } + Pair(pairID, inv.key, inv.name)
                invites = invites.filter { it.id != inv.id }
                sent = sent.mapValues { if (it.value == "invite:" + inv.id) pairID else it.value }
                notify("${inv.name} ha aperto la richiesta su WILCO", "Da ora vi scrivete direttamente dall'app.")
                continue
            }
            if (kind == "direct") {
                val pub = m.optString("pub")
                val key = sharedKey(pub) ?: continue
                // il nome lo prendo dalla rubrica (stessa chiave pubblica), così si può rispondere subito
                val name = onWilco.firstOrNull { it.pub == pub }?.name ?: ""
                pairs = pairs.filter { it.id != pairID } + Pair(pairID, key, name); continue
            }
            val box = m.optString("box").ifEmpty { null } ?: continue
            var pair = pairs.firstOrNull { it.id == pairID }
            var p = pair?.let { open(box, it.key) }
            if (p == null) {
                // collegamento che non conosco o con la chiave cambiata: provo con le chiavi di chi ha WILCO in rubrica
                for (f in onWilco) {
                    val k = sharedKey(f.pub) ?: continue
                    val o = open(box, k) ?: continue
                    val np = Pair(pairID, k, pair?.name?.ifEmpty { null } ?: f.name)
                    pairs = pairs.filter { it.id != pairID } + np
                    pair = np; p = o; break
                }
            }
            // non leggibile: non confermo la consegna, così il server non lo cancella
            if (pair == null || p == null) { mk?.let { keys.remove(it) }; continue }
            // collegamento senza nome: prende quello di chi scrive
            if (pair.name.isEmpty() && !p.from.isNullOrBlank()) {
                pairs = pairs.map { if (it.id == pairID) it.copy(name = p.from!!) else it }
                pair = pair.copy(name = p.from!!)
            }
            dispatch(p, pairID, pair)
        }
        if (keys.isNotEmpty()) call("ack", auth().put("keys", JSONArray(keys)))
        Store.bump()
    }

    /** applica un messaggio già aperto (anche usato dalla prova automatica) */
    internal suspend fun dispatch(p: Payload, pairID: String, pair: Pair) {
        val who = pair.name.ifEmpty { p.from ?: "" }
        when (p.t) {
            "deleg" -> accept(p, pairID)
            "evt" -> receiveEvent(p, pairID, p.from?.ifBlank { null } ?: pair.name)
            "evr" -> if (!(p.kind ?: "").startsWith("m")) receiveReply(p, who)
            "nudge" -> notify("$who ti ricorda", "\"${p.title ?: ""}\"" + (p.due?.let { " entro il " + it.format(Fmt.dmy) } ?: ""))
            "done", "undo" -> (localTask(p, pairID) ?: if (sent.containsKey(p.id)) Store.task(p.id) else null)?.let { t ->
                // solo per cose che ho davvero mandato io
                val d = p.t == "done"
                val already = t.done && d
                val note = p.notes?.trim().orEmpty()
                var nt = t.copy(done = d, completedAt = if (d) (t.completedAt ?: System.currentTimeMillis()) else null)
                if (note.isNotEmpty()) nt = nt.copy(notes = (t.notes?.let { "$it\n\n" } ?: "") + "Nota di $who: $note")
                Store.applyingRemote = true; Store.upsert(nt); Store.applyingRemote = false
                if (d && note.isNotEmpty()) notify("$who ha chiuso e ha aggiunto una nota", "«${t.title}» · 💬 $note", "done")
                else if (d && !already) notify("$who ha fatto: ${t.title}", "L'ha segnata come fatta. La trovi nello Storico di In & Out.", "done")
            }
            "wilco" -> localTask(p, pairID)?.let { t ->
                val note = p.notes?.trim().orEmpty()
                val at = p.start?.let(::fromSw)
                var nt = t
                if (at != null) nt = nt.copy(due = at.toLocalDate(), time = if (t.time != null) at.toLocalTime() else null)
                if (note.isNotEmpty()) nt = nt.copy(notes = (t.notes?.let { "$it\n\n" } ?: "") + "Nota di $who: $note")
                Store.applyingRemote = true; Store.upsert(nt); Store.applyingRemote = false
                acked = acked + (t.id to (nt.due ?: LocalDate.now()))
                val body = nt.due?.let { "Ricevuto, lo fa entro il " + it.format(Fmt.dmy) } ?: "Ricevuto, lo fa"
                notify("$who: WILCO ✅ ${t.title}", if (note.isEmpty()) body else "$body · 💬 $note", "accepted")
            }
            "no" -> localTask(p, pairID)?.let { t ->
                declined = declined + (t.id to System.currentTimeMillis())
                declinedUnseen = declinedUnseen + t.id
                notify("$who non può: ${t.title}", "Ha rifiutato la richiesta. La trovi in In & Out: chiedila a qualcun altro o cambiala.", "refused")
            }
            "due" -> localTask(p, pairID)?.let { t ->
                val at = p.start?.let(::fromSw)
                val nd = at?.toLocalDate() ?: p.due
                val nt = t.copy(due = nd, time = if (t.time != null && at != null) at.toLocalTime() else t.time)
                if (nt.due != t.due || nt.time != t.time) {
                    Store.applyingRemote = true; Store.upsert(nt); Store.applyingRemote = false
                    if (acked.containsKey(t.id) && nd != null) acked = acked + (t.id to nd)
                    notify("$who ha spostato la scadenza", "\"${t.title}\"" + (nd?.let { " ora entro il " + it.format(Fmt.dmy) } ?: ""), "moved")
                }
            }
            // progetti, gruppi d'agenda e proposte di spostamento: non ancora su Android
            else -> {}
        }
    }

    /** impegno ricevuto in copia (nuovo, modificato, o risposta all'orario che avevo proposto io) */
    private fun receiveEvent(p: Payload, pairID: String, from: String) {
        val id = pairID + ":" + p.id
        val k = p.kind ?: ""
        // cambi che l'iPhone manda quando l'impegno è già stato concordato
        if (k in listOf("move", "moveok", "movecancel", "moveout", "cancel")) {
            if (k == "cancel" || k == "moveout") {
                events = events.filter { it.id != id }
                notify("$from ha tolto un impegno", "«${p.title ?: "Impegno"}». Se l'avevi accettato, toglilo dalla tua agenda.", "moved")
            } else if (p.start != null && (k == "move" || k == "moveok")) {
                events = events.map { if (it.id == id) it.copy(start = swMillis(p.start), end = p.end?.let(::swMillis)) else it }
                inserted[id]?.let { eid ->
                    com.gianlucagiorgi.wilco.data.Agenda.updateEvent(app, eid, p.title ?: "Impegno", fromSw(p.start), p.end?.let(::fromSw), p.allDay ?: false, p.place)
                }
                notify("$from ha spostato un impegno", "«${p.title ?: "Impegno"}» · " + dmyTime(swMillis(p.start), p.allDay ?: false), "moved")
            }
            return
        }
        val start = p.start?.let(::swMillis) ?: System.currentTimeMillis()
        var e = SharedEvent(id, from, p.title ?: "Impegno", start, p.end?.let(::swMillis), p.allDay ?: false, p.place, p.link, what = p.what)
        val whenTxt = dmyTime(start, e.allDay)
        val mine = myAlt[id]
        if (k == "update" && !inserted.containsKey(id) && mine != null) {
            // risposta all'orario che avevo proposto
            myAlt = myAlt - id
            val before = events.firstOrNull { it.id == id }?.start
            if (kotlin.math.abs(start - mine) < 60_000) {
                insert(app, e)
                notify("$from ha accettato il tuo orario", "\"${e.title}\" · $whenTxt. È nella tua agenda.", "accepted")
            } else {
                events = events.filter { it.id != id } + e
                val same = before?.let { kotlin.math.abs(it - start) < 60_000 } ?: false
                notify(if (same) "$from tiene l'orario di prima" else "$from propone un altro orario", "\"${e.title}\" · $whenTxt. Rispondi da In & Out.",
                    if (same) "refused" else "proposed")
            }
        } else if (k == "update") {
            // modifica di un impegno già ricevuto: sostituisce la copia in attesa, o aggiorna quella accettata
            e = e.copy(update = true)
            events = events.filter { it.id != id } + e
            notify("$from ha cambiato un impegno", "\"${e.title}\" ora è il $whenTxt. Lo aggiorni da In & Out.", "moved")
        } else if (events.none { it.id == id }) {
            events = events + e
            notify("$from ti manda un impegno", "\"${e.title}\" · $whenTxt. Lo trovi in In & Out.")
        }
    }

    /** risposta a un impegno che ho mandato io */
    private fun receiveReply(p: Payload, from: String) {
        val kind = p.kind ?: "no"
        val alt = if (kind == "alt") p.start?.let(::swMillis) else null
        val r = EventReply(java.util.UUID.randomUUID().toString(), from, p.title ?: "", kind, alt, p.notes?.trim()?.ifEmpty { null },
            p.id, System.currentTimeMillis())
        replies = replies + r
        copies = copies.map { if (it.ref == p.id && it.to.equals(from, true)) it.copy(state = if (alt != null) "alt" else kind) else it }
        val head = when (kind) { "ok" -> "ha accettato"; "alt" -> "propone un altro orario"; else -> "ha rifiutato" }
        notify("$from $head", "«${r.title}»" + (alt?.let { " · " + dmyTime(it, false) } ?: "") + (r.note?.let { " · 💬 $it" } ?: ""),
            if (kind == "alt") "proposed" else if (kind == "ok") "accepted" else "refused")
    }

    private fun localTask(p: Payload, pair: String): LocalTask? {
        if (sent[p.id] == pair) Store.task(p.id)?.let { return it }
        return received.entries.firstOrNull { it.value.pair == pair && it.value.remoteID == p.id }?.key?.let(Store::task)
    }

    /** Una richiesta ricevuta: resta in In & Out finché non dico WILCO (o Rifiuta) */
    private suspend fun accept(p: Payload, pair: String) {
        if (received.values.any { it.pair == pair && it.remoteID == p.id }) return
        val from = p.from?.ifBlank { null } ?: pairs.firstOrNull { it.id == pair }?.name ?: ""
        if (from.isNotEmpty()) pairs = pairs.map { if (it.id == pair && it.name.isEmpty()) it.copy(name = from) else it }
        val at = p.start?.let(::fromSw)
        var t = LocalTask(
            title = p.title ?: "Richiesta", due = at?.toLocalDate() ?: LocalDate.now(),
            notes = "Richiesta da $from via WILCO" + (p.notes?.let { "\n\n$it" } ?: ""),
            askKind = p.kind,
        )
        if (p.kind == "event" && at != null) {
            // impegno: giorno e ora precisi
            t = t.copy(time = at.toLocalTime(), durationMin = p.end?.let { ((swMillis(it) - swMillis(p.start!!)) / 60_000).toInt().coerceAtLeast(5) } ?: 60)
        }
        if (p.kind == "deadline") {
            // scadenza: i promemoria scelti da chi la chiede; va in Scadenze quando l'accetto con WILCO
            t = t.copy(warnDays = p.warn ?: listOf(7, 3, 1))
            if (p.allDay == false && at != null) t = t.copy(time = at.toLocalTime())
        }
        pending = pending + t.id
        Store.upsert(t)
        // segnata subito come ricevuta: due controlli della posta insieme non creano due copie
        received = received + (t.id to Received(pair, p.id))
        val key = pairs.firstOrNull { it.id == pair }?.key
        if (key != null) p.files?.forEach { f ->
            val r = call("blob-get", auth().put("id", f.blob)) ?: return@forEach
            openBytes(r.getString("box"), key)?.let { Attachments.add(app, t.id, f.name, it) }
        }
        val kindTxt = when (p.kind) { "deadline" -> "Scadenza"; "event" -> "Impegno"; else -> "Entro il" }
        notify("$from ti chiede: ${t.title}",
            (t.due?.let { "$kindTxt " + (if (p.kind == null) "" else "il ") + it.format(Fmt.dmy) + (t.time?.let { tm -> " alle " + tm.format(Fmt.time) } ?: "") } ?: "Trovi tutto in WILCO → In & Out") +
                (p.files?.takeIf { it.isNotEmpty() }?.let { " · ${it.size} allegati" } ?: ""))
    }

    /** "Elimina tutto": via dal server telefono, coppie e messaggi in attesa */
    suspend fun forget() {
        if (Store.str("link.secret").isNotEmpty()) call("forget", auth().put("pairs", JSONArray(pairs.map { it.id })))
        listOf("link.secret", "link.device", "link.kx").forEach { Store.setStr(it, "") }
        onWilco = emptyList()
    }
}

/** Allegati delle attività: file nella memoria privata dell'app. */
object Attachments {
    private fun dir(ctx: Context, id: String) = File(ctx.filesDir, "attachments/$id").apply { mkdirs() }
    fun list(ctx: Context, id: String): List<File> = dir(ctx, id).listFiles()?.sortedBy { it.name } ?: emptyList()
    fun add(ctx: Context, id: String, name: String, data: ByteArray): File {
        var f = File(dir(ctx, id), name.replace("/", "_")); var n = 2
        while (f.exists()) { f = File(dir(ctx, id), "${name.substringBeforeLast('.')} $n.${name.substringAfterLast('.', "bin")}"); n++ }
        f.writeBytes(data); return f
    }
    fun addUri(ctx: Context, id: String, uri: Uri): File? = runCatching {
        val name = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "Allegato"
        val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        add(ctx, id, name, bytes)
    }.getOrNull()
    fun move(ctx: Context, from: String, to: String) {
        val a = dir(ctx, from); val b = dir(ctx, to)
        a.listFiles()?.forEach { it.renameTo(File(b, it.name)) }
        a.delete()
    }
}

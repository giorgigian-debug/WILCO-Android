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
    data class Payload(
        val t: String, val id: String, val title: String? = null, val due: LocalDate? = null,
        val from: String? = null, val notes: String? = null, val files: List<Pair2>? = null,
        // impegno mandato in copia (t = "evt"): date e ore esatte, in secondi dal 1/1/2001
        val start: Double? = null, val end: Double? = null, val allDay: Boolean? = null,
        val place: String? = null, val link: String? = null,
    )
    /** impegno ricevuto in copia da un altro utente WILCO, in attesa di "Inserisci" */
    data class SharedEvent(
        val id: String, val from: String, val title: String, val start: Long, val end: Long?,
        val allDay: Boolean, val place: String?, val link: String?,
    )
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
                optString("place").ifEmpty { null }, optString("link").ifEmpty { null })
        } } }
        set(v) = Store.setStr("link.events", JSONArray(v.map { e -> JSONObject().put("id", e.id).put("from", e.from).put("title", e.title)
            .put("start", e.start).apply { e.end?.let { put("end", it) } }.put("allDay", e.allDay)
            .apply { e.place?.let { put("place", it) }; e.link?.let { put("link", it) } } }).toString())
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

    fun encode(p: Payload): ByteArray = JSONObject().apply {
        put("t", p.t); put("id", p.id)
        p.title?.let { put("title", it) }; p.due?.let { put("due", swiftDate(it)) }
        p.from?.let { put("from", it) }; p.notes?.let { put("notes", it) }
        p.files?.let { f -> put("files", JSONArray(f.map { JSONObject().put("name", it.name).put("blob", it.blob) })) }
        p.start?.let { put("due", it) }   // per "evt" la data è l'inizio esatto
        p.end?.let { put("end", it) }; p.allDay?.let { put("allDay", it) }
        p.place?.let { put("place", it) }; p.link?.let { put("link", it) }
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

    suspend fun delegate(t: LocalTask): SendResult {
        register()
        var p = Payload("deleg", t.id, t.title, t.due, Settings.myName)
        val known = pair(t.person) ?: directPair(t.person)
        if (known != null) {
            val ex = extras(t, known.key); p = p.copy(notes = ex.notes, files = ex.files)
            val box = seal(p, known.key) ?: return SendResult.Failed
            call("send", auth().put("pair", known.id).put("kind", "deleg").put("box", box)) ?: return SendResult.Failed
            sent = sent + (t.id to known.id)
            return SendResult.Sent
        }
        val key = b64(random(32))
        val ex = extras(t, key); p = p.copy(notes = ex.notes, files = ex.files)
        val box = seal(p, key) ?: return SendResult.Failed
        val res = call("invite", auth().put("box", box)) ?: return SendResult.Failed
        val id = res.getString("id")
        invites = invites + Invite(id, key, t.person ?: "", t.id)
        sent = sent + (t.id to "invite:$id")
        return SendResult.InviteLink(res.getString("url") + "#k=" + key)
    }

    /** Manda la copia di un impegno a chi ha WILCO: lo trova in In arrivo e lo inserisce nel suo calendario. */
    suspend fun sendEvent(i: com.gianlucagiorgi.wilco.data.AgendaItem, to: String): Boolean {
        register()
        val pair = pair(to) ?: directPair(to) ?: return false
        fun sw(t: java.time.LocalDateTime) = (t.atZone(ZoneId.systemDefault()).toEpochSecond() - SWIFT_EPOCH).toDouble()
        val p = Payload("evt", java.util.UUID.randomUUID().toString().uppercase(), i.title, null, Settings.myName,
            start = sw(i.start), end = sw(i.end), allDay = i.allDay || !i.hasTime, place = i.location,
            link = com.gianlucagiorgi.wilco.data.MeetingLinks.find(i.notes ?: "") ?: com.gianlucagiorgi.wilco.data.MeetingLinks.find(i.location ?: ""))
        val box = seal(p, pair.key) ?: return false
        return call("send", auth().put("pair", pair.id).put("kind", "evt").put("box", box)) != null
    }

    /** "Inserisci": l'impegno ricevuto va nel calendario predefinito (o resta in WILCO se non si può scrivere). */
    fun insert(ctx: Context, e: SharedEvent): String {
        events = events.filter { it.id != e.id }
        val start = Instant.ofEpochMilli(e.start).atZone(ZoneId.systemDefault()).toLocalDateTime()
        val end = e.end?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
        val cal = com.gianlucagiorgi.wilco.data.Agenda.defaultWritableCalendar(ctx)
        if (cal == null) {
            Store.upsert(LocalTask(title = e.title, due = start.toLocalDate(), time = if (e.allDay) null else start.toLocalTime(), notes = "Da ${e.from} via WILCO"))
            return "«${e.title}» inserito in WILCO"
        }
        val minutes = if (end != null) java.time.Duration.between(start, end).toMinutes().toInt().coerceAtLeast(5) else 60
        val ok = com.gianlucagiorgi.wilco.data.Agenda.addEvent(ctx, cal.first, e.title, start.toLocalDate(),
            if (e.allDay) null else start.toLocalTime(), minutes, e.place, e.link)
        if (!ok) { events = events + e; return "" }
        return "«${e.title}» inserito in ${cal.second}"
    }

    suspend fun nudge(t: LocalTask): Boolean {
        val p = pair(t.person) ?: return false
        if (sent[t.id] != p.id) return false
        val box = seal(Payload("nudge", t.id, t.title, t.due, Settings.myName), p.key) ?: return false
        return call("send", auth().put("pair", p.id).put("kind", "nudge").put("box", box)) != null
    }

    fun reportDone(localID: String, done: Boolean) {
        val r = received[localID] ?: return
        val p = pairs.firstOrNull { it.id == r.pair } ?: return
        val box = seal(Payload(if (done) "done" else "undo", r.remoteID, from = Settings.myName), p.key) ?: return
        io.launch { call("send", auth().put("pair", p.id).put("kind", if (done) "done" else "undo").put("box", box)) }
    }

    /** WILCO su una richiesta ricevuta: accetto con una data e lo dico a chi me l'ha chiesta */
    fun acknowledge(localID: String, due: LocalDate): Boolean {
        val r = received[localID] ?: return false
        val p = pairs.firstOrNull { it.id == r.pair } ?: return false
        Store.task(localID)?.let { Store.applyingRemote = true; Store.upsert(it.copy(due = due)); Store.applyingRemote = false }
        val box = seal(Payload("wilco", r.remoteID, Store.task(localID)?.title, due, Settings.myName), p.key) ?: return false
        io.launch { call("send", auth().put("pair", p.id).put("kind", "wilco").put("box", box)) }
        return true
    }

    private suspend fun dueChanged(t: LocalTask) {
        val target = received[t.id]?.let { r -> pairs.firstOrNull { it.id == r.pair }?.let { it to r.remoteID } }
            ?: sent[t.id]?.let { pid -> pairs.firstOrNull { it.id == pid }?.let { it to t.id } } ?: return
        val box = seal(Payload("due", target.second, t.title, t.due, Settings.myName), target.first.key) ?: return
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
        return "Collegato con $name: da ora le sue richieste arrivano qui."
    }

    /** scarica e applica i messaggi in arrivo (all'apertura e ogni 15 minuti) */
    suspend fun sync() {
        if (Store.str("link.secret").isEmpty()) return
        val res = call("inbox", auth()) ?: return
        val msgs = res.optJSONArray("messages") ?: return
        if (msgs.length() == 0) return
        val keys = JSONArray()
        for (i in 0 until msgs.length()) {
            val m = msgs.getJSONObject(i)
            keys.put(m.optString("key"))
            val kind = m.optString("kind"); val pairID = m.optString("pair")
            if (kind == "accepted") {
                val inv = invites.firstOrNull { it.id == m.optString("invite") } ?: continue
                pairs = pairs.filter { it.name.lowercase() != inv.name.lowercase() } + Pair(pairID, inv.key, inv.name)
                invites = invites.filter { it.id != inv.id }
                sent = sent.mapValues { if (it.value == "invite:" + inv.id) pairID else it.value }
                Notifier.show(app, "${inv.name} ha aperto la richiesta su WILCO", "Da ora vi scrivete direttamente dall'app.")
                continue
            }
            if (kind == "direct") {
                val pub = m.optString("pub")
                val key = sharedKey(pub) ?: continue
                // il nome lo prendo dalla rubrica (stessa chiave pubblica), così si può rispondere subito
                val name = onWilco.firstOrNull { it.pub == pub }?.name ?: ""
                pairs = pairs.filter { it.id != pairID } + Pair(pairID, key, name); continue
            }
            val pair = pairs.firstOrNull { it.id == pairID } ?: continue
            val p = open(m.optString("box"), pair.key) ?: continue
            // collegamento senza nome: prende quello di chi scrive
            if (pair.name.isEmpty() && !p.from.isNullOrBlank()) pairs = pairs.map { if (it.id == pairID) it.copy(name = p.from) else it }
            when (p.t) {
                "deleg" -> accept(p, pairID)
                "evt" -> {
                    val from = p.from?.ifBlank { null } ?: pair.name
                    val start = p.start?.let { ((it + SWIFT_EPOCH) * 1000).toLong() } ?: System.currentTimeMillis()
                    val e = SharedEvent(pairID + ":" + p.id, from, p.title ?: "Impegno", start,
                        p.end?.let { ((it + SWIFT_EPOCH) * 1000).toLong() }, p.allDay ?: false, p.place, p.link)
                    if (events.none { it.id == e.id }) {
                        events = events + e
                        val dt = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault())
                        Notifier.show(app, "$from ti manda un impegno", "\"${e.title}\" · " + dt.toLocalDate().format(Fmt.dmy) +
                            (if (e.allDay) "" else " alle " + dt.toLocalTime().format(Fmt.time)) + ". Lo trovi in In arrivo.", "inbox")
                    }
                }
                "nudge" -> Notifier.show(app, "${pair.name} ti ricorda", "\"${p.title ?: ""}\"" + (p.due?.let { " entro il " + it.format(Fmt.dmy) } ?: ""))
                "done", "undo" -> Store.task(p.id)?.let { t ->
                    val d = p.t == "done"
                    Store.upsert(t.copy(done = d, completedAt = if (d) System.currentTimeMillis() else null))
                    if (d) Notifier.show(app, "${pair.name} ha fatto: ${t.title}", "Segnato come ricevuto in WILCO.")
                }
                "wilco" -> localTask(p, pairID)?.let { t ->
                    Store.applyingRemote = true; Store.upsert(t.copy(due = p.due ?: t.due)); Store.applyingRemote = false
                    acked = acked + (t.id to (p.due ?: t.due ?: LocalDate.now()))
                    Notifier.show(app, "${pair.name}: WILCO ✅ ${t.title}", "Ricevuto, lo fa" + (p.due?.let { " entro il " + it.format(Fmt.dmy) } ?: ""))
                }
                "due" -> localTask(p, pairID)?.takeIf { it.due != p.due }?.let { t ->
                    Store.applyingRemote = true; Store.upsert(t.copy(due = p.due)); Store.applyingRemote = false
                    if (acked.containsKey(t.id) && p.due != null) acked = acked + (t.id to p.due)
                    Notifier.show(app, "${pair.name} ha spostato la scadenza", "\"${t.title}\"" + (p.due?.let { " ora entro il " + it.format(Fmt.dmy) } ?: ""))
                }
            }
        }
        call("ack", auth().put("keys", keys))
    }

    private fun localTask(p: Payload, pair: String): LocalTask? {
        if (sent[p.id] == pair) Store.task(p.id)?.let { return it }
        return received.entries.firstOrNull { it.value.pair == pair && it.value.remoteID == p.id }?.key?.let(Store::task)
    }

    private suspend fun accept(p: Payload, pair: String) {
        if (received.values.any { it.pair == pair && it.remoteID == p.id }) return
        val from = p.from?.ifBlank { null } ?: pairs.firstOrNull { it.id == pair }?.name ?: ""
        if (from.isNotEmpty()) pairs = pairs.map { if (it.id == pair && it.name.isEmpty()) it.copy(name = from) else it }
        val t = LocalTask(
            title = p.title ?: "Richiesta", due = p.due ?: LocalDate.now(),
            notes = "Richiesta da $from via WILCO" + (p.notes?.let { "\n\n$it" } ?: ""),
        )
        Store.upsert(t)
        val key = pairs.firstOrNull { it.id == pair }?.key
        if (key != null) p.files?.forEach { f ->
            val r = call("blob-get", auth().put("id", f.blob)) ?: return@forEach
            openBytes(r.getString("box"), key)?.let { Attachments.add(app, t.id, f.name, it) }
        }
        received = received + (t.id to Received(pair, p.id))
        Notifier.show(app, "$from ti chiede: ${t.title}",
            (p.due?.let { "Entro il " + it.format(Fmt.dmy) } ?: "Trovi tutto in WILCO → In arrivo") +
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

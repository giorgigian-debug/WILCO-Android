package com.gianlucagiorgi.wilco

import android.content.Context
import android.util.Log
import com.gianlucagiorgi.wilco.data.Agenda
import com.gianlucagiorgi.wilco.data.Features
import com.gianlucagiorgi.wilco.data.LocalTask
import com.gianlucagiorgi.wilco.data.Settings
import com.gianlucagiorgi.wilco.data.Store
import com.gianlucagiorgi.wilco.link.WilcoLink
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime

/**
 * Prova automatica (solo sul telefono virtuale di GitHub, avviata con l'extra "wilcotest"):
 * 1) prove di logica dei messaggi, compatibili con l'iPhone; 2) giro delle pagine con le foto.
 * Scrive nel log "WILCOTEST …": il workflow fa una foto a ogni "foto <nome>" e controlla che non ci siano KO.
 */
object SelfTest {
    private const val TAG = "WILCOTEST"
    private const val PAIR = "selftest"
    private var ko = 0
    private fun log(s: String) = Log.i(TAG, s)
    private fun check(name: String, ok: Boolean) { if (!ok) ko++; log("$name " + if (ok) "OK" else "KO") }

    /** prima di disegnare: niente pagine di benvenuto né scelta del profilo */
    fun prepare() {
        Settings.onboarded = true
        Features.apply(Features.Profile.FULL)
        if (Settings.myName.isBlank()) Settings.myName = "Collaudo Android"
        Store.setStr("agenda.view", "WEEK")
    }

    suspend fun run(ctx: Context) {
        log("inizio")
        delay(4000)
        runCatching { logic(ctx) }.onFailure { ko++; log("logica KO eccezione ${it.javaClass.simpleName}: ${it.message}") }
        Store.bump()
        tour()
        cleanup()
        log("risultato " + if (ko == 0) "tutto OK" else "$ko KO")
        log("fine")
    }

    private suspend fun logic(ctx: Context) {
        val key = WilcoLink.b64(ByteArray(32) { (it * 7 + 3).toByte() })
        WilcoLink.pairs = WilcoLink.pairs.filter { it.id != PAIR } + WilcoLink.Pair(PAIR, key, "Mario Rossi")
        val pair = WilcoLink.pairs.first { it.id == PAIR }
        val tomorrow = LocalDate.now().plusDays(1)

        // cifratura e formato (come CryptoKit e JSONEncoder dell'iPhone)
        val p0 = WilcoLink.Payload("deleg", "ID-1", "Prova", tomorrow, "Mario", start = WilcoLink.sw(tomorrow.atTime(10, 0)),
            kind = "deadline", warn = listOf(3, 1), what = "task", allDay = false)
        val back = WilcoLink.openBytes(WilcoLink.sealBytes(WilcoLink.encode(p0), key)!!, key)?.let(WilcoLink::decode)
        check("busta cifrata andata e ritorno", back != null)
        check("campi kind warn what", back?.kind == "deadline" && back.warn == listOf(3, 1) && back.what == "task" && back.allDay == false)
        check("ora esatta", back?.start == p0.start && back?.due == tomorrow)

        // richiesta Impegno: con ora e durata, fuori dall'agenda finché non dico WILCO
        WilcoLink.dispatch(WilcoLink.Payload("deleg", "REQ-EVT", "Riunione budget", null, "Mario Rossi",
            start = WilcoLink.sw(tomorrow.atTime(10, 0)), end = WilcoLink.sw(tomorrow.atTime(11, 30)), allDay = false, kind = "event"), PAIR, pair)
        val ev = Store.tasks.value.firstOrNull { it.title == "Riunione budget" }
        check("richiesta impegno ricevuta", ev != null && ev.time == LocalTime.of(10, 0) && ev.durationMin == 90 && ev.askKind == "event")
        check("richiesta in attesa fuori dall'agenda", ev != null && WilcoLink.isPending(ev.id) &&
            Agenda.items(ctx, tomorrow, tomorrow).none { it.taskId == ev.id })
        // seconda consegna dello stesso messaggio: niente doppioni
        WilcoLink.dispatch(WilcoLink.Payload("deleg", "REQ-EVT", "Riunione budget", null, "Mario Rossi",
            start = WilcoLink.sw(tomorrow.atTime(10, 0)), kind = "event"), PAIR, pair)
        check("niente doppioni", Store.tasks.value.count { it.title == "Riunione budget" } == 1)

        // richiesta Scadenza con l'ora e i promemoria di chi la chiede
        WilcoLink.dispatch(WilcoLink.Payload("deleg", "REQ-DL", "Relazione trimestrale", null, "Mario Rossi",
            start = WilcoLink.sw(tomorrow.plusDays(4).atTime(17, 0)), allDay = false, kind = "deadline", warn = listOf(3, 1)), PAIR, pair)
        val dl = Store.tasks.value.firstOrNull { it.title == "Relazione trimestrale" }
        check("richiesta scadenza con ora e promemoria", dl != null && dl.time == LocalTime.of(17, 0) && dl.warnDays == listOf(3, 1))

        // WILCO: entra in agenda; la scadenza va in Scadenze
        if (ev != null) {
            WilcoLink.acknowledge(ev.id, tomorrow, LocalTime.of(10, 0))
            check("WILCO: in agenda", !WilcoLink.isPending(ev.id) && Agenda.items(ctx, tomorrow, tomorrow).any { it.taskId == ev.id })
        }
        if (dl != null) {
            WilcoLink.acknowledge(dl.id, dl.due!!, dl.time)
            check("WILCO: scadenza in Scadenze", Store.task(dl.id)?.deadline == true)
        }
        // una terza resta da decidere, per la foto di In & Out
        WilcoLink.dispatch(WilcoLink.Payload("deleg", "REQ-TODO", "Firma il verbale", tomorrow.plusDays(2), "Mario Rossi"), PAIR, pair)

        // impegno in copia, poi la sua modifica (stesso id)
        val s1 = WilcoLink.sw(tomorrow.atTime(15, 0))
        WilcoLink.dispatch(WilcoLink.Payload("evt", "s-prova", "Cena di squadra", null, "Mario Rossi", start = s1,
            end = WilcoLink.sw(tomorrow.atTime(17, 0)), allDay = false, place = "Brescia", what = "event"), PAIR, pair)
        check("impegno in copia ricevuto", WilcoLink.events.any { it.id == "$PAIR:s-prova" && !it.update })
        val s2 = WilcoLink.sw(tomorrow.atTime(18, 0))
        WilcoLink.dispatch(WilcoLink.Payload("evt", "s-prova", "Cena di squadra", null, "Mario Rossi", start = s2,
            allDay = false, kind = "update", what = "event"), PAIR, pair)
        val upd = WilcoLink.events.filter { it.id == "$PAIR:s-prova" }
        check("modifica: una sola copia, aggiornata", upd.size == 1 && upd[0].update && upd[0].start == ((s2 + 978_307_200L) * 1000).toLong())

        // richiesta mandata da me: rifiutata, poi un'altra accettata con nota
        val mine = LocalTask(title = "Preventivo stampante", person = "Mario Rossi", due = tomorrow.plusDays(3))
        Store.upsert(mine); WilcoLink.sent = WilcoLink.sent + (mine.id to PAIR)
        WilcoLink.dispatch(WilcoLink.Payload("no", mine.id, mine.title, from = "Mario Rossi"), PAIR, pair)
        check("rifiuto ricevuto", WilcoLink.declined.containsKey(mine.id) && mine.id in WilcoLink.declinedUnseen)
        val mine2 = LocalTask(title = "Biglietti treno", person = "Mario Rossi", due = tomorrow.plusDays(5))
        Store.upsert(mine2); WilcoLink.sent = WilcoLink.sent + (mine2.id to PAIR)
        WilcoLink.dispatch(WilcoLink.Payload("wilco", mine2.id, mine2.title, tomorrow.plusDays(6), "Mario Rossi", notes = "Li prendo lunedì",
            start = WilcoLink.sw(tomorrow.plusDays(6).atStartOfDay())), PAIR, pair)
        check("WILCO ricevuto con nota", WilcoLink.acked.containsKey(mine2.id) && Store.task(mine2.id)?.notes?.contains("Li prendo lunedì") == true &&
            Store.task(mine2.id)?.due == tomorrow.plusDays(6))

        // risposta a un impegno che ho mandato: altro orario
        WilcoLink.copies = WilcoLink.copies + WilcoLink.SentCopy("s-mio", "task:x", "Mario Rossi", "Punto con Mario",
            System.currentTimeMillis() + 86_400_000L, "wait", System.currentTimeMillis())
        WilcoLink.dispatch(WilcoLink.Payload("evr", "s-mio", "Punto con Mario", null, "Mario Rossi", kind = "alt",
            start = WilcoLink.sw(tomorrow.atTime(16, 30))), PAIR, pair)
        check("risposta altro orario", WilcoLink.replies.any { it.ref == "s-mio" && it.kind == "alt" && it.alt != null } &&
            WilcoLink.copies.any { it.ref == "s-mio" && it.state == "alt" })
        // proposta di spostamento dell'iPhone nuovo: Android la ignora senza bloccarsi
        WilcoLink.dispatch(WilcoLink.Payload("mv", "x", "Altro", from = "Mario Rossi"), PAIR, pair)
        check("messaggi che Android non conosce ignorati", true)
        check("storico scritto", WilcoLink.log.size >= 5)
    }

    private suspend fun shot(name: String, wait: Long = 2500) { delay(wait); log("foto $name"); delay(3500) }

    private suspend fun tour() {
        Nav.sheet.value = Sheet.NONE
        Nav.tab.value = 0; shot("agenda-settimana")
        Nav.tab.value = 1; Store.setStr("agenda.view", "TODAY"); shot("scadenze")
        Nav.tab.value = 0; shot("agenda-oggi")
        Nav.tab.value = 1; Store.setStr("agenda.view", "MONTH"); delay(1500)
        Nav.tab.value = 0; shot("agenda-mese")
        Store.setStr("agenda.view", "WEEK")
        Nav.tab.value = 2; shot("in-out")
        Nav.tab.value = 3; shot("assistente")
        Nav.tab.value = 0
        Nav.sheet.value = Sheet.BRIEFING; shot("briefing")
        Nav.sheet.value = Sheet.DEBRIEF; shot("debriefing")
        Nav.sheet.value = Sheet.REVIEW; shot("revisione")
        Nav.sheet.value = Sheet.SETTINGS; shot("impostazioni")
        Nav.sheet.value = Sheet.NONE
    }

    private fun cleanup() {
        val titles = setOf("Riunione budget", "Relazione trimestrale", "Firma il verbale", "Preventivo stampante", "Biglietti treno")
        Store.tasks.value.filter { it.title in titles }.forEach { Store.remove(it.id) }
        WilcoLink.events = WilcoLink.events.filter { !it.id.startsWith("$PAIR:") }
        WilcoLink.replies = WilcoLink.replies.filter { it.ref != "s-mio" }
        WilcoLink.copies = WilcoLink.copies.filter { it.ref != "s-mio" }
        WilcoLink.received = WilcoLink.received.filterValues { it.pair != PAIR }
        WilcoLink.sent = WilcoLink.sent.filterValues { it != PAIR }
        WilcoLink.pairs = WilcoLink.pairs.filter { it.id != PAIR }
    }
}

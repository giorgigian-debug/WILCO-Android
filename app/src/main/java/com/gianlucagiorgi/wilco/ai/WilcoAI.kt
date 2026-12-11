package com.gianlucagiorgi.wilco.ai

import com.gianlucagiorgi.wilco.BuildConfig
import com.gianlucagiorgi.wilco.data.AgendaExport
import com.gianlucagiorgi.wilco.data.AgendaItem
import com.gianlucagiorgi.wilco.data.Fmt
import com.gianlucagiorgi.wilco.data.Insights
import com.gianlucagiorgi.wilco.link.WilcoLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/**
 * Claude tramite il server WILCO (incluso con WILCO Pro; in beta aperta per tutti).
 * Partono solo titoli, giorni, orari e nomi dei calendari, e solo dopo il consenso.
 * TODO Play Billing: header "X-Wilco-Purchase" con il token d'acquisto, da verificare sul server.
 */
object WilcoAI {
    sealed class Result { data class Ok(val text: String) : Result(); data class Err(val msg: String) : Result() }

    suspend fun raw(kind: String, system: String, prompt: String): Result = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(BuildConfig.SERVER_URL.trimEnd('/') + "/ask").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 60000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("X-Wilco-Device", WilcoLink.aiDevice)
            c.outputStream.use { it.write(JSONObject().put("kind", kind).put("system", system).put("prompt", prompt).toString().toByteArray()) }
            when (c.responseCode) {
                200 -> Result.Ok(JSONObject(c.inputStream.bufferedReader().readText()).optString("text").trim())
                402 -> Result.Err("Claude è incluso con WILCO Pro.")
                429 -> Result.Err("Hai usato tutte le domande di questo mese.")
                503 -> Result.Err("L'assistente non è attivo in questo momento.")
                else -> Result.Err("Non riesco a raggiungere l'assistente. Riprova tra poco.")
            }
        }.getOrElse { Result.Err("Sei offline? Non riesco a raggiungere l'assistente.") }
    }

    /** Domanda libera sull'agenda: stesse istruzioni dell'app iPhone. */
    suspend fun ask(question: String, items: List<AgendaItem>): Result {
        val today = LocalDate.now()
        val mon = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val df = DateTimeFormatter.ofPattern("EEEE d MMMM", Fmt.it)
        val mf = DateTimeFormatter.ofPattern("EEEE d MMMM HH:mm", Fmt.it)
        val meetings = items.filter { it.isMeeting }.distinctBy { it.title + it.start }
            .joinToString("\n") { "- " + it.start.format(mf) + " · " + it.displayTitle + if (it.isVideoCall) " (VTC)" else "" }
        val facts = Insights.compute(items).joinToString("\n") { "- " + it.text }
        val system = """
            Sei l'assistente di agenda di un manager. Oggi è ${today.format(df)}. "Questa settimana" va da ${mon.format(df)} a ${mon.plusDays(6).format(df)}; "la prossima settimana" va da ${mon.plusDays(7).format(df)} a ${mon.plusDays(13).format(df)}. Rispondi in italiano. PRIMA rispondi direttamente e con precisione alla domanda (es. un numero, poi l'elenco con giorno e ora, una riga per impegno). Usa solo gli impegni forniti; per le riunioni usa l'elenco RIUNIONI. Niente premesse. Dai consigli solo se la domanda li chiede (es. "organizza", "cosa posso spostare"), al massimo 5 punti brevi. FORMATO (testo semplice, niente tabelle né titoli #): prima riga = sintesi breve. Poi una riga per impegno: "- 09:00 Titolo" oppure "- Tutto il giorno: Titolo"; titoli puliti, senza indirizzi mail. Se ci sono più giorni, metti il giorno da solo su una riga che finisce con ":" (es. "Lunedì 14 dicembre:"). Conflitti o avvisi su una riga che inizia con "Attenzione:".
        """.trimIndent()
        val prompt = """
            AGENDA ([x] = fatto):
            ${AgendaExport.text(items)}

            RIUNIONI (riconosciute da WILCO):
            ${meetings.ifEmpty { "nessuna" }}

            OSSERVAZIONI GIÀ CALCOLATE:
            ${facts.ifEmpty { "nessuna" }}

            DOMANDA: $question
        """.trimIndent()
        return raw("ask", system, prompt)
    }

    /** Verdetto del debriefing scritto dall'AI con i soli numeri. */
    suspend fun verdict(numbers: String): Result = raw(
        "ask",
        "Sei il coach di un manager. In italiano, massimo 3 frasi asciutte, commenta questi numeri della giornata e dai un solo consiglio concreto per domani. Niente elenchi.",
        numbers,
    )

    /** Domanda o ricerca? (per la barra in alto) */
    fun isQuestion(q: String): Boolean {
        val t = q.trim().lowercase()
        if (t.endsWith("?")) return true
        return Regex("^(che|cosa|quando|quanti|quante|quale|quali|come|dove|chi|ho |devo|posso|organizza|riassumi|domani|oggi|questa settimana|la prossima)").containsMatchIn(t) && t.split(" ").size >= 3
    }
}

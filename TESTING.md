# WILCO Android — guida al collaudo

## Installare (la prima volta)
1. Accetta l'invito di Gianluca al repo **WILCO-Android** (arriva per email da GitHub).
2. Sul telefono Android apri **Chrome** e vai su github.com. Accedi con il tuo account GitHub.
3. Apri `github.com/giorgigian-debug/WILCO-Android/releases/tag/test`.
4. In fondo alla pagina, sotto **Assets**, tocca **WILCO-test.apk**. Chrome lo scarica (circa 22 MB). Se chiede conferma, tocca **Scarica comunque**.
5. A download finito tocca **Apri**. La prima volta Android chiede di **consentire le app da questa origine**: tocca **Impostazioni**, accendi **Consenti da questa origine** per Chrome, poi torna indietro.
6. Tocca **Installa**. Se compare **Play Protect** ("app non riconosciuta"), tocca **Altri dettagli** → **Installa comunque**.
7. Apri **WILCO**: 5 pagine di benvenuto, poi consenti **Calendario** e **Notifiche**, e scegli un profilo.
8. Widget: tieni premuto sulla Home → **Widget** → **WILCO** → trascinalo sulla Home.

## Aggiornare
Stessi passi 3-6: la nuova versione si installa **sopra** la precedente, senza disinstallare e senza perdere i dati.
Ogni push su `main` crea una nuova build e sostituisce la release `test`. Il titolo della release dice il numero di build.

> La chiave in `test-signing/` serve solo ai test. Per Play Store useremo un'altra chiave, fuori dal repo.

## Cosa provare (in ordine)
- [ ] **Primo avvio**: 5 schermate di benvenuto, salto, permesso calendari e notifiche.
- [ ] **Agenda**: griglia del mese, lista del giorno, spunte, linea rossa dell'ora, arretrati.
- [ ] **+ con frase libera**: "Dentista domani alle 15" → evento corretto nel calendario giusto.
- [ ] **Widget** oggi/domani: aggiunta alla Home, aggiornamento dopo una spunta, apertura app al tocco.
- [ ] **Scadenze**: avviso X giorni prima, anche ad app chiusa.
- [ ] **Briefing / Debriefing**: Fatto, Domani, Lunedì, Delega, Ignora solo oggi.
- [ ] **Assistente** (serve Pro): consenso privacy, risposta impaginata.
- [ ] **Impostazioni**: scelta calendari, titoli in maiuscolo, Elimina tutto.
- [ ] **Viste** Oggi / 3 giorni / Settimana / Mese (scelta ricordata alla riapertura).
- [ ] **Da spuntare**: un evento di ieri non spuntato compare in cima; spuntato sparisce; "Sposta tutti".
- [ ] **Evento di più giorni**: spuntare un giorno non spunta gli altri.
- [ ] **Sposta**: Oggi · Domani · Lunedì · Altra data; l'evento si sposta davvero nel calendario.
- [ ] **Annulla** (freccia in alto): spunte e spostamenti, fino a 15 passi.
- [ ] **Conferme**: banner verde a ogni azione, rosso per "Di nuovo da fare".
- [ ] **Profilo al primo avvio** e Impostazioni → Funzioni WILCO (accese/spente).
- [ ] **Suono di spunta** e **festa** quando spunti l'ultima cosa di oggi.
- [ ] **Priorità ★** (max 3 al giorno), **Carburante**, **Fatti del giorno** (tocco su "3/6 fatti").
- [ ] **Check-list** in un impegno; "le azioni del dopo diventano impegni".
- [ ] **Scrivi a / Chiama** in un titolo → WhatsApp, SMS, Email, Chiama.
- [ ] **Luogo** → Naviga apre le mappe.
- [ ] **Revisione settimanale** e PDF; notifica venerdì alle 18 (se accesa).
- [ ] **Solleciti automatici** delle deleghe (se accesi).
- [ ] **Dettatura** (microfono) in + e nell'Assistente; **Fotocamera** negli allegati.
- [ ] **Widget**: spunta dalla casella senza aprire l'app; "N da spuntare".
- [ ] **Condividi** un impegno a un contatto WILCO → l'altro lo trova in In & Out → **Accetta / Altro orario / Rifiuta** (anche da/verso iPhone).
- [ ] Sposta un impegno che hai condiviso → **«Mandi anche la modifica?»** → all'altro arriva aggiornato, non doppio.
- [ ] **Richieste** da In & Out → Chiedi a qualcuno (+): **Da fare / Scadenza / Impegno**. Chi riceve: **WILCO · Altra data · Rifiuta**; la casella compare solo dopo il WILCO.
- [ ] Richiesta **rifiutata**: chi l'ha mandata la vede in rosso; **WILCO con nota**: la nota arriva.
- [ ] **In & Out**: Novità, Ti hanno chiesto, Ricevuti su WILCO, Condivisi, Aspetti da altri, **Storico**; **Ricordaglielo** (WILCO, WhatsApp, SMS, Mail, Chiama, Teams, Slack).
- [ ] **Link riunione** in un nuovo impegno (link fissi in Impostazioni) e **Entra** nei dettagli.
- [ ] **Dimensione del testo** (Impostazioni → Aspetto), anche nel widget.
- [ ] **Deleghe Android ↔ iPhone**: invio, ricezione, pollice WILCO, scadenza uguale sui due telefoni.

## Prova automatica
Il workflow **Prova su Android virtuale** (Actions → Run workflow) installa l'ultima APK su un telefono virtuale pulito, la apre e fa il giro delle pagine con le foto (artifact `prova-android-<n>`). Le prove di logica dei messaggi stanno in `SelfTest.kt`.

## Telefoni
Se possibile: un Pixel (Android "pulito"), un **Samsung** e uno **Xiaomi**. Sugli ultimi due controllare che avvisi e sincronizzazione ogni 15 minuti funzionino anche con lo schermo spento da un po' (risparmio batteria).

## Segnalare un problema
Apri una **Issue** nel repo con: modello del telefono, versione Android, numero di build, cosa hai fatto, cosa ti aspettavi, screenshot se c'è.

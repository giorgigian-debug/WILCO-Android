# WILCO Android — guida al collaudo

## Installare
1. Dal telefono Android apri il repo su GitHub → **Releases** → **WILCO test** → scarica `WILCO-test.apk`.
2. Aprilo e consenti l'installazione da origini sconosciute (solo per il browser che usi).
3. Le build successive si installano **sopra** la precedente: non serve disinstallare e i dati restano.

Ogni push su `main` crea una nuova build e sostituisce la release `test`. Il numero di build è in Impostazioni → Info app (versione `0.1.<n>`).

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
- [ ] **Deleghe Android ↔ iPhone**: invio, ricezione, pollice WILCO, scadenza uguale sui due telefoni.

## Telefoni
Se possibile: un Pixel (Android "pulito"), un **Samsung** e uno **Xiaomi**. Sugli ultimi due controllare che avvisi e sincronizzazione ogni 15 minuti funzionino anche con lo schermo spento da un po' (risparmio batteria).

## Segnalare un problema
Apri una **Issue** nel repo con: modello del telefono, versione Android, numero di build, cosa hai fatto, cosa ti aspettavi, screenshot se c'è.

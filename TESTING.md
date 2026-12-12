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
- [ ] **Deleghe Android ↔ iPhone**: invio, ricezione, pollice WILCO, scadenza uguale sui due telefoni.

## Telefoni
Se possibile: un Pixel (Android "pulito"), un **Samsung** e uno **Xiaomi**. Sugli ultimi due controllare che avvisi e sincronizzazione ogni 15 minuti funzionino anche con lo schermo spento da un po' (risparmio batteria).

## Segnalare un problema
Apri una **Issue** nel repo con: modello del telefono, versione Android, numero di build, cosa hai fatto, cosa ti aspettavi, screenshot se c'è.

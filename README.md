# WILCO per Android

Versione Android di WILCO, l'agenda per manager già su iPhone (SwiftUI). Kotlin + Jetpack Compose, minSdk 26, target 35.
Tutta l'interfaccia è in italiano.

## Compilare

- Android Studio (Ladybug o successivo) → *Open* sulla cartella. Gradle 8.11, AGP 8.7, Kotlin 2.0.
- Il wrapper non è incluso: `gradle wrapper --gradle-version 8.11.1` una volta, poi `./gradlew assembleDebug`.
- La CI (`.github/workflows/build.yml`) compila a ogni push e allega l'APK di debug agli *Artifacts* della run.

## Struttura

```
app/src/main/java/com/gianlucagiorgi/wilco/
  MainActivity.kt        Application, 4 schede (Agenda, Scadenze, In arrivo, Assistente), fogli, deep link
  data/Models.kt         AgendaItem (evento o attività), LocalTask, formati data italiani
  data/Store.kt          tutto in SharedPreferences (JSON): attività, eventi spuntati, impostazioni
  data/Agenda.kt         CalendarContract (Instances): lettura, sposta, nuovo evento; Insights (sovrapposizioni); testo per l'AI
  link/WilcoLink.kt      deleghe tra telefoni: cifratura, server, contatti; Attachments
  ai/WilcoAI.kt          /ask del server (Claude), stesse istruzioni dell'iPhone
  notify/Notifier.kt     canali, briefing/debriefing/scadenze con AlarmManager, SyncWorker ogni 15'
  widget/AgendaWidget.kt widget Glance: oggi con linea rossa + domani
  ui/                    schermate Compose (Theme, Agenda, Scadenze, In arrivo, Briefing, Debriefing, Assistente, Impostazioni, Onboarding)
```

## Regole di prodotto (valgono anche su iPhone)

- **Privacy**: i dati restano sul telefono. Il server vede solo buste cifrate e le cancella appena consegnate.
- **AI**: solo con WILCO Pro (Claude via server). Prima del primo invio serve il consenso esplicito (`Settings.aiConsent`).
  Partono solo domanda, titoli, giorni, orari e nomi dei calendari. Mai note, allegati, luoghi o invitati.
- **Scadenze** nelle checklist solo nei giorni di preavviso e il giorno stesso.
- Colore unico arancione `#FF9500`, tema scuro, titoli in MAIUSCOLO (impostabile).
- Nell'app non si usa mai la parola "pilota".

## Server

`https://wilco-ai.giorgi-gian.workers.dev` (Cloudflare Worker, codice nel repo iOS in `server/wilco-ai/worker.js`).

| Endpoint | Cosa fa |
|---|---|
| `POST /ask` `{kind:"ask"\|"title", system, prompt}` → `{text}` | Claude. Header `X-Wilco-Device` (beta aperta) o `X-Wilco-Transaction` (abbonamento Apple). 402 non Pro, 429 quota (150/mese) |
| `POST /v1/link/device` `{device, secret, token, platform:"android"}` | registra il telefono |
| `invite` `{…auth, box}` → `{id, url}` | invito: il link si manda all'altro con `#k=<chiave>` |
| `claim` `{…auth, id}` → `{pair, box}` | chi riceve apre il link |
| `send` `{…auth, pair, kind, box}` | messaggio cifrato all'altro (kind: deleg, nudge, done, undo, wilco, due) |
| `inbox` → `{messages:[{key, kind, pair, box\|invite\|pub}]}`, `ack` `{keys}` | ricezione e conferma (si cancellano) |
| `phone-set` `{hash, pub}`, `phone-find` `{hashes}` → `{found:[{hash,pub}]}` | contatti su WILCO (solo impronte) |
| `pair-direct` `{hash, pub}` → `{pair}` | collegamento diretto, la chiave la calcolano i due telefoni |
| `blob-put` `{box}` → `{id}`, `blob-get` `{id}` → `{box}` | allegati cifrati (≤15 MB, cancellati alla consegna) |
| `forget` `{pairs}`, `unpair` `{pair}` | elimina tutto / scollega |

`auth` = `{device, secret}`: UUID del telefono e segreto casuale (32 byte base64url), creati al primo uso.

## Compatibilità con iPhone (importante)

Il formato è identico all'app iOS (CryptoKit), quindi Android e iPhone si scambiano deleghe:

- **Busta**: AES-256-GCM, `nonce(12) | cifrato | tag(16)` in base64url senza `=` (il `combined` di CryptoKit).
- **Payload** JSON: `{t, id, title?, due?, from?, notes?, files?:[{name, blob}]}`.
  `due` è un **Double in secondi dal 1/1/2001** (default di `JSONEncoder` in Swift), mezzanotte locale.
- **Collegamento diretto**: X25519 (BouncyCastle `rfc7748.X25519`, chiavi raw 32 byte), poi HKDF-SHA256 con salt `"wilco"`, info vuota, 32 byte.
- **Impronta del numero**: `SHA-256("wilco-ph-v1|" + cifre con prefisso 39)` in esadecimale minuscolo.
- **Link**: `https://…/d/<id>#k=<chiave>`; la pagina apre `wilco://d/<id>#k=…`. Entrambi sono gestiti dal manifest.

## Cosa manca (da fare)

1. **Notifiche push (FCM)**: oggi la sync è ogni 15' con WorkManager + all'apertura. Serve un progetto Firebase,
   `google-services.json`, l'invio del token in `WilcoLink.register(token)` e nel worker la funzione `push()`
   per `platform === "android"` (oggi esce subito). Account di servizio FCM nei segreti di Cloudflare.
2. **Abbonamento Pro con Google Play Billing** e verifica lato server (Play Developer API), come `verifyPro` per Apple.
   In beta (`OPEN_BETA=1`) l'AI funziona per tutti con `X-Wilco-Device`.
3. **Fotocamera** negli allegati (FileProvider già configurato, manca il `TakePicture`).
4. **Dettatura** nella barra dell'Assistente (`SpeechRecognizer`, su iPhone invio automatico dopo 1,6 s di silenzio).
5. **Revisione settimanale** (venerdì 18:00), **avviso di partenza** con tempo di viaggio, **template**, suoni personalizzati.
6. Firma di release e pubblicazione su Play Console (pacchetto `com.gianlucagiorgi.wilco`).
7. Test su più produttori (Samsung/Xiaomi limitano gli allarmi in background: valutare `setExactAndAllowWhileIdle`).

## Contatti

Prodotto: Gianluca Giorgi. Per dubbi sul comportamento, l'app iPhone su TestFlight è il riferimento.

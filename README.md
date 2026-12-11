# Cashflow per Android

APK che apre la web app [Cashflow](https://expense-manager-v2-two.vercel.app/) a schermo intero dentro Chrome
(Trusted Web Activity): login Google, sincronizzazione su Drive e aggiornamenti della web app restano identici.

Le prossime fasi aggiungono la lettura delle notifiche della banca (spese da confermare) e l'aggiornamento
automatico dell'APK.

## Build

GitHub Actions compila e firma l'APK a ogni push (`.github/workflows/build.yml`). Sul branch `main` pubblica anche
una Release con l'APK (anche come `Cashflow.apk`, linkato dalla web app come ultima versione).

Secret richiesti nel repository (Settings > Secrets and variables > Actions):

| Secret | Contenuto |
| --- | --- |
| `CASHFLOW_KEYSTORE_BASE64` | il file della chiave di firma (`.jks`) in base64 |
| `CASHFLOW_KEYSTORE_PASSWORD` | la sua password (alias della chiave: `cashflow`) |

La chiave va conservata: senza la stessa chiave gli aggiornamenti non si installano sopra la versione precedente,
e la sua impronta SHA-256 è quella pubblicata dalla web app in `/.well-known/assetlinks.json`.

## Build in locale

Con Android Studio: apri la cartella e avvia `app`. Per una release firmata imposta le variabili
`CASHFLOW_KEYSTORE_PATH`, `CASHFLOW_KEYSTORE_PASSWORD`, `CASHFLOW_KEY_PASSWORD` e `CASHFLOW_KEY_ALIAS`.

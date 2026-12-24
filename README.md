# Ladebuch

Lade-Tagebuch fürs Elektroauto: Ladung mit Datum und kWh eintragen, Ort antippen (Daheim, Arbeit, Sonstiges), fertig.
Die Auswertung zeigt Monat, Jahr und Gesamt mit Anteilen, gestapelten Säulen, aufsummiertem Verlauf, Kosten und Solaranteil.

## Android-App

Neueste Version: **[Ladebuch.apk](https://github.com/Hiaselabs/ladebuch/releases/latest/download/Ladebuch.apk)** (alle Versionen unter [Releases](https://github.com/Hiaselabs/ladebuch/releases))

- Installieren: APK im Browser herunterladen und öffnen. Beim ersten Mal fragt Android, ob der Browser Apps installieren darf.
- Updaten: neue APK einfach über die installierte App drüberinstallieren. Die Einträge bleiben erhalten.
- Die Einträge liegen nur auf dem Handy. Unter „Daten und Einstellungen“ gibt es Backup (landet in `Download/Ladebuch`), CSV-Export und Import.

Jeder Push auf `main`, der `docs/` oder `android/` ändert, baut über GitHub Actions eine neue APK und legt ein Release an.

## Web-Version

Läuft auch direkt im Browser: **https://hiaselabs.github.io/ladebuch/** (Einträge bleiben im jeweiligen Browser).

## Aufbau

| Ordner | Inhalt |
| --- | --- |
| `docs/index.html` | Die komplette App als eine HTML-Datei, läuft auch im Browser |
| `android/` | Android-Hülle (WebView), packt `docs/` als Assets in die APK |
| `.github/workflows/android.yml` | Baut, signiert und veröffentlicht die APK |

Standardwerte (in der App änderbar): Haushaltsstrom 0,37 €/kWh, Arbeit 0 €/kWh, öffentlich AC 0,52 €/kWh, Solaranteil 0 %, Solarstrom 0,08 €/kWh.

## Signierschlüssel

Updates klappen nur, wenn jede APK mit demselben Schlüssel signiert ist. Der Schlüssel liegt nicht im Repo, sondern in zwei Actions-Secrets:

- `KEYSTORE_B64`: die Schlüsseldatei als Base64-Text
- `KEYSTORE_PASSWORD`: das Passwort dazu

Fehlt eines davon, baut der Workflow keine APK.

### Schlüsselwechsel (vorbereitet, noch nicht ausgeführt)

Die Datei `android/ladebuch.jks` lag bis zum 24.12.2026 im Repo und steht weiter in der Git-Historie. Sie ist mit einem Passwort geschützt, aber alle Versionen bis 1.0.8 sind mit diesem Schlüssel signiert. Wer das Passwort errät, könnte gefälschte Updates signieren. Deshalb ist die Ablösung vorbereitet:

1. Secret `ANDROID_KEYSTORE_PASSWORD` anlegen (mindestens 24 zufällige Zeichen, auch im Passwortmanager speichern).
2. Unter Actions „Schlüsselwechsel“ mit der Eingabe `WECHSELN` starten.
3. Danach „Android-App bauen“ starten. Die neue Version lässt sich über die alte installieren, die Einträge bleiben erhalten. Android nimmt danach keine Updates mehr an, die nur mit dem alten Schlüssel signiert sind.

`KEYSTORE_B64` und `KEYSTORE_PASSWORD` müssen bleiben, sie werden für den Nachweis des Wechsels weiter gebraucht.

## Lizenz

Der Code steht unter der [MIT-Lizenz](LICENSE). Die Schriften Red Hat Display und Red Hat Text stehen unter der SIL Open Font License (`docs/fonts/`).

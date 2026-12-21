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

Updates klappen nur, wenn jede APK mit demselben Schlüssel signiert ist. Der Schlüssel liegt als `android/ladebuch.jks` im Repo, verschlüsselt (AES-256) mit einem langen Zufallspasswort.
Das Passwort steht nur im Actions-Secret `KEYSTORE_PASSWORD`. Ohne das Secret baut der Workflow keine APK.

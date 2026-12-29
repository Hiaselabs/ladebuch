# Ladebuch

Lade-Tagebuch fürs Elektroauto: Ladung mit Datum und kWh eintragen, Ort antippen (Daheim, Arbeit, Sonstiges), fertig.
Die Auswertung zeigt Monat, Jahr und Gesamt mit Anteilen, gestapelten Säulen, aufsummiertem Verlauf, Kosten und Solaranteil.

## Ladungen aus Screenshots

Unter „Aus Screenshot oder Text übernehmen“ lassen sich Screenshots der Liste aus der Lade-App wählen, auch mehrere auf einmal. Datum und kWh liest eine eingebaute Texterkennung direkt auf dem Gerät, auch ohne Internet. Der Ausschnitt aus dem Screenshot steht neben jedem Wert, der Wert lässt sich vor dem Übernehmen ändern. Was schon erfasst ist, wird markiert und nicht mit übernommen, auch wenn der eigene Eintrag gerundet ist (19 und 19,3 kWh).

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
| `docs/ocr/` | Texterkennung für Screenshots (Tesseract mit deutschem Modell, Apache-Lizenz 2.0) und die Auswertung in `ocr.js` |
| `android/` | Android-Hülle (WebView), packt `docs/` als Assets in die APK |
| `.github/workflows/android.yml` | Baut, signiert und veröffentlicht die APK |

Standardwerte (in der App änderbar): Haushaltsstrom 0,37 €/kWh, Arbeit 0 €/kWh, öffentlich AC 0,52 €/kWh, Solaranteil 0 %, Solarstrom 0,08 €/kWh.

## Signierschlüssel

Updates klappen nur, wenn jede APK mit demselben Schlüssel signiert ist. Der Schlüssel liegt nicht im Repo, sondern in zwei Actions-Secrets:

- `KEYSTORE_B64`: die Schlüsseldatei als Base64-Text
- `KEYSTORE_PASSWORD`: das Passwort dazu

Fehlt eines davon, baut der Workflow keine APK.

### Schlüsselwechsel (seit 24.12.2026)

Die Datei `android/ladebuch.jks` lag bis zum 24.12.2026 im Repo und steht weiter in der Git-Historie. Sie ist mit einem Passwort geschützt, aber alle Versionen bis 1.0.9 sind mit diesem Schlüssel signiert. Wer das Passwort errät, könnte gefälschte Updates signieren. Deshalb gibt es seit dem 24.12.2026 einen neuen Schlüssel: Er liegt verschlüsselt im Zweig `android-signing`, das Passwort nur im Secret `ANDROID_KEYSTORE_PASSWORD`.

Alle Versionen ab 1.0.10 tragen den neuen Schlüssel und einen Nachweis, dass der alte ihn abgelöst hat. Sie lassen sich über die alte Version installieren, die Einträge bleiben erhalten. **Erst wenn eine dieser Versionen installiert ist, ist das Handy geschützt:** Android nimmt danach keine Updates mehr an, die nur mit dem alten Schlüssel signiert sind.

Fingerabdruck des Zertifikats (SHA-256, prüfen mit `apksigner verify --print-certs Ladebuch.apk`, nicht zu verwechseln mit der Prüfsumme der Datei in `Ladebuch.apk.sha256`):

- neu, ab 1.0.10: `7a7b0d592e7f15b749ec468305eaf6e6b83f01138c124275607ee025c64cf6ab`
- alt, bis 1.0.9: `f9acada66987711c66ad7c46952eca303abc59d4e91fb68b38e6d1458c2a79d0`

`KEYSTORE_B64` und `KEYSTORE_PASSWORD` müssen bleiben, sie werden für den Nachweis des Wechsels weiter gebraucht.

## Lizenz

Der Code steht unter der [MIT-Lizenz](LICENSE). Die Schriften Red Hat Display und Red Hat Text stehen unter der SIL Open Font License (`docs/fonts/`).

#!/usr/bin/env bash
# Signierschlüssel ablösen, ohne dass die App neu installiert werden muss (Android: „Key Rotation“, Schema v3).
#
#   schluesselwechsel.sh neu       <alter.jks> <ordner>                  neuen Schlüssel und Nachweis erzeugen
#   schluesselwechsel.sh signieren <alter.jks> <ordner> <app.apk>        APK mit neuem Schlüssel und Nachweis signieren
#
# Passwörter kommen nur aus der Umgebung: ALT_PASS (bisheriger Schlüssel) und NEU_PASS (neuer Schlüssel).
# Der Nachweis („lineage“) ist vom alten Schlüssel unterschrieben und belegt den Wechsel. Er ist nicht geheim.
set -euo pipefail
ALIAS=ladebuch
SIGNER=${APKSIGNER:-}
if [ -z "$SIGNER" ]; then
  BT=${ANDROID_HOME:-/x}/build-tools
  if [ -d "$BT" ]; then SIGNER="$BT/$(ls "$BT" | sort -V | tail -1)/apksigner"; else SIGNER=apksigner; fi
fi
: "${ALT_PASS:?fehlt}" "${NEU_PASS:?fehlt}"
export ALT_PASS NEU_PASS
fehler(){ echo "::error title=Schlüsselwechsel::$*" >&2; exit 1; }
fp(){ keytool -exportcert -keystore "$1" -alias "$ALIAS" "-storepass:env" "$2" 2>/dev/null | sha256sum | cut -d' ' -f1; }

case "${1:-}" in
  neu)
    ALT=$2; DIR=$3
    [ "${#NEU_PASS}" -ge 24 ] || fehler "Das neue Passwort ist zu kurz. Nimm mindestens 24 zufällige Zeichen."
    [ "$NEU_PASS" != "$ALT_PASS" ] || fehler "Das neue Passwort muss ein anderes sein als das bisherige."
    mkdir -p "$DIR"
    [ ! -e "$DIR/neu.p12" ] || fehler "Es gibt schon einen neuen Schlüssel."
    keytool -genkeypair -keystore "$DIR/neu.p12" -storetype PKCS12 -alias "$ALIAS" \
      -storepass:env NEU_PASS -keypass:env NEU_PASS -keyalg RSA -keysize 4096 -validity 20000 \
      -dname "CN=Hiaselabs Ladebuch, O=Hiaselabs, C=DE" 2>/dev/null
    # Der alte Schlüssel darf nach dem Wechsel keine Updates mehr einspielen (kein Rollback, keine gemeinsamen Rechte).
    "$SIGNER" rotate --out "$DIR/lineage" \
      --old-signer --ks "$ALT" --ks-key-alias "$ALIAS" --ks-pass env:ALT_PASS \
        --set-installed-data true --set-shared-uid false --set-permission false --set-rollback false --set-auth false \
      --new-signer --ks "$DIR/neu.p12" --ks-key-alias "$ALIAS" --ks-pass env:NEU_PASS
    echo "Neuer Schlüssel und Nachweis erzeugt."
    ;;
  signieren)
    ALT=$2; DIR=$3; APK=$4
    # Neuere Werkzeuge tragen den Wechsel sonst erst ab Android 13 ein. Ladebuch läuft ab Android 10.
    AB=(); if "$SIGNER" sign --help 2>&1 | grep -q -- --rotation-min-sdk-version; then AB=(--rotation-min-sdk-version 28); fi
    "$SIGNER" sign --min-sdk-version 29 "${AB[@]}" --lineage "$DIR/lineage" \
      --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
      --ks "$ALT" --ks-key-alias "$ALIAS" --ks-pass env:ALT_PASS \
      --next-signer --ks "$DIR/neu.p12" --ks-key-alias "$ALIAS" --ks-pass env:NEU_PASS "$APK"
    # Nachprüfen: gültig, mit dem neuen Schlüssel signiert, und der Nachweis nennt alten und neuen.
    OUT=$("$SIGNER" verify --min-sdk-version 29 --print-certs "$APK") || fehler "Die signierte APK ist ungültig."
    LIN=$("$SIGNER" lineage --in "$APK" --print-certs)
    A=$(fp "$ALT" ALT_PASS); N=$(fp "$DIR/neu.p12" NEU_PASS)
    [ "$A" != "$N" ] || fehler "Alter und neuer Schlüssel sind gleich."
    grep -q "$N" <<<"$OUT" || fehler "Die APK ist nicht mit dem neuen Schlüssel signiert."
    if grep -q "$A" <<<"$OUT"; then fehler "Die APK gilt noch als mit dem alten Schlüssel signiert."; fi
    grep -q "$A" <<<"$LIN" && grep -q "$N" <<<"$LIN" || fehler "Der Nachweis des Wechsels fehlt in der APK."
    echo "Signiert mit dem neuen Schlüssel ($N), abgelöst: $A"
    ;;
  *) sed -n 2,9p "$0"; exit 2 ;;
esac

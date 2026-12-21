# Simple Document Scanner / Dokumentenscanner

Android-App (Kotlin, Jetpack Compose) zum Scannen von Dokumenten: Kamera-Scan → Editor → durchsuchbares PDF (On-Device-OCR) → Teilen.
UI auf Deutsch und Englisch (folgt der Systemsprache).

- Scan: ML Kit Document Scanner (Google Play Services, Kantenerkennung, Zuschnitt)
- OCR: ML Kit Text Recognition (Latin-Modell im APK, offline)
- PDF: PdfBox-Android, Bild + unsichtbare Textebene exakt an den Wortpositionen
- Speicher: Room + Bilddateien in `filesDir/documents/<id>/`
- Editor: Seiten hinzufügen, per Drag & Drop (langes Drücken) umsortieren, drehen, löschen, neu scannen
- minSdk 30 (Android 11), Package `de.frechsack.simplescanner`

## Öffnen & Bauen
1. In Android Studio: *Open* → diesen Ordner wählen (Studio lädt SDK-Teile bei Bedarf nach).
2. Gerät anschließen und *Run*, oder per Konsole: `./gradlew assembleDebug`
   → `app/build/outputs/apk/debug/app-debug.apk`

## Release-APK zum Sideloaden
1. Keystore erzeugen: `keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias scanner`
2. `keystore.properties` im Projektstamm anlegen (wird nicht eingecheckt):
   ```
   storeFile=release.jks
   storePassword=...
   keyAlias=scanner
   keyPassword=...
   ```
3. `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`

Keystore sichern: Updates lassen sich nur mit demselben Schlüssel installieren.

## Hinweise
- Beim ersten Scan lädt Google Play Services das Scanner-Modul einmalig nach (Internet nötig).
- Drehen schreibt das Bild neu (JPEG, Qualität 95) und startet die Texterkennung für die Seite neu.

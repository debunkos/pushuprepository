# Pushup – Android-Projekt

Diese App ist die Pushup-Web-App in einer Android-Hülle (WebView). Kamera, Mikrofon und Pulssensoren (Bluetooth LE) laufen nativ, die App braucht keine Internetberechtigung.

## APK bauen, Weg A: ohne Installation (GitHub)
1. Auf github.com ein neues Repository anlegen.
2. Den Inhalt dieses Ordners hochladen (alle Dateien und Ordner, auch `.github/workflows/build.yml`). Tipp: Fehlt der versteckte Ordner `.github`, in GitHub über „Add file → Create new file“ den Pfad `.github/workflows/build.yml` eintippen und den Inhalt einfügen.
3. Reiter „Actions“ → „Build APK“ → „Run workflow“ (läuft nach dem Hochladen auch automatisch).
4. Nach etwa 3 bis 5 Minuten unter „Artifacts“ die Datei „Pushup-APK“ herunterladen, entpacken, `app-debug.apk` aufs Handy kopieren und antippen. Dabei „Installation aus unbekannten Quellen“ für den jeweiligen Dateimanager erlauben.

## APK bauen, Weg B: Android Studio
1. Ordner in Android Studio öffnen („Open“), warten bis Gradle fertig ist (Android Studio schlägt fehlende Teile selbst vor).
2. Menü „Build → Build Bundle(s) / APK(s) → Build APK(s)“.
3. Die Datei liegt in `app/build/outputs/apk/debug/app-debug.apk`.

## Hinweise
- Das ist eine Debug-APK (automatisch signiert, zum Selbstinstallieren). Für den Play Store braucht es eine Release-Signierung.
- Daten (Verlauf, Einstellungen) liegen im App-Speicher. „App-Daten löschen“ entfernt sie. Nutze vorher das Backup unter „Optionen“.
- Web Bluetooth gibt es in der Android-WebView nicht. Deshalb sucht und verbindet `BleBridge.kt` den Pulssensor nativ. Die Sensor muss das Standard-Herzfrequenzprofil senden.
- Der Haftungsausschluss in der App gilt unverändert.

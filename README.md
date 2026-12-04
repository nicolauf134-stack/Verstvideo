# VersteckVideo

Spielt Videos aus einem versteckten Ordner ab, am Handy und in Android Auto. Das Bild läuft nur im Stand, der Ton auch während der Fahrt. Mit den Lenkradtasten springst du zum nächsten bzw. vorherigen Video.

## So funktioniert es
- **Ordner wählen:** Die Auswahl zeigt auch versteckte Ordner (🔒, Name beginnt mit einem Punkt). Optional werden die Unterordner mit eingelesen.
- **Erkennung:** Videos werden an der Endung erkannt oder, bei Dateien ohne Endung, am Dateiinhalt (MP4/MOV/3GP, MKV/WebM, AVI, TS, FLV …). Die Dateien werden nur gelesen, nie verändert.
- **Im Auto gibt es zwei Einträge:**
  - **VersteckVideo** (Medien-App): Liste und Ton, auch während der Fahrt. Lenkradtasten Vor/Zurück wechseln das Video.
  - **VersteckVideo Bild**: Das Video mit Bild, aber nur, wenn das Auto etwa 10 Sekunden steht.
- Die App merkt sich, wo du in jedem Video warst. Lange drücken auf ein Video spielt es von vorne.

## Grenzen
- Dateien, die eine Tresor-App **verschlüsselt** hat, kann keine andere App abspielen.
- Ordner unter `Android/data` sind seit Android 11 für andere Apps gesperrt.

## Installieren
1. Unter **Actions** den letzten grünen Lauf öffnen, **VersteckVideo-APK** herunterladen, entpacken und `app-debug.apk` installieren.
2. In der App auf **Ordner wählen** tippen und **„Zugriff auf alle Dateien“** erlauben. Außerdem Standort, Benachrichtigungen und gegebenenfalls „Fahrzeugdaten“ erlauben.
3. In Android Auto unter Entwicklereinstellungen **Unbekannte Quellen** einschalten (ist bei dir für AutoVideo schon erledigt).

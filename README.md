# VersteckVideo

Spielt Videos aus einem (versteckten) Ordner ab, am Handy und in Android Auto.

## Funktionen
- **Kachel-Ansicht mit Vorschaubildern** und Videolänge. Oben eine Karte „Zuletzt gespielt“.
- **Durchwischen:** Video antippen öffnet den Vollbild-Player. Hoch/runter wischen = nächstes/vorheriges Video.
- **Favoriten:** Herz antippen (oder Kachel lange drücken) kopiert das Video in den Unterordner `.Favoriten` (versteckt, nicht in der Galerie). Das Original bleibt unverändert. Herz erneut = Kopie löschen.
- **Ordner-Auswahl** zeigt auch versteckte Ordner (🔒). Videos ohne Dateiendung werden am Inhalt erkannt.
- **Dauerschleife:** Jedes Video startet von vorne und wiederholt sich am Ende, bis du zum nächsten wechselst.

## Android Auto
- **VersteckVideo** (Medien-App): Reiter „Alle Videos“ und „Favoriten“ mit Vorschaubildern. Läuft auch während der Fahrt (nur Ton).
  - Videos laufen in Dauerschleife. Lenkrad Vor/Zurück = nächstes/vorheriges Video (immer von vorne).
  - Zusätzliche Tasten ±30 Sekunden im Player.
- **VersteckVideo Bild**: Das Video mit Bild, aber nur, wenn das Auto etwa 10 Sekunden steht (Tacho oder GPS). Beim Losfahren wird das Bild sofort schwarz, der Ton läuft weiter.

## Grenzen
- Von einer Tresor-App verschlüsselte Dateien kann keine App abspielen.
- Ordner unter `Android/data` sind seit Android 11 gesperrt.
- Den Bild-Teil kann Google mit einem Android-Auto-Update blockieren. Der Ton-Teil ist offiziell unterstützt.

## Installieren
1. Unter **Actions** den letzten grünen Lauf öffnen, **VersteckVideo-APK** laden, entpacken, `app-debug.apk` installieren (über die alte Version drüber).
2. In der App oben rechts auf 📁 tippen und „Zugriff auf alle Dateien“ erlauben.
3. Android Auto: Entwicklereinstellungen → **Unbekannte Quellen** an.

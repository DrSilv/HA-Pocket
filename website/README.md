# Webseite ha-pocket.de

Die Projekt-Webseite – eine statische Seite ohne Cookies, Tracking oder fremde Server.
Sprachen (17): Deutsch, Englisch, Ukrainisch, Französisch, Spanisch, Italienisch, Portugiesisch, Niederländisch, Polnisch, Tschechisch, Dänisch, Schwedisch, Norwegisch, Finnisch, Isländisch, Griechisch, Türkisch. Russisch bewusst nicht.
Schriften: Comic Neue, ergänzt um Comic Relief für Kyrillisch, Griechisch und erweiterte lateinische Zeichen (beide SIL OFL, Lizenzen in `public/assets/fonts/`).

## Aufbau

| Ordner / Datei | Inhalt |
|---|---|
| `src/template.html` | Vorlage der Startseite mit Platzhaltern `{{schlüssel}}` |
| `src/i18n_*.py` | Texte je Sprache (alle Sprachen haben dieselben Schlüssel) |
| `src/i18n_extra.py` | Menü, Geräte-Prüfung, neuere Funktionen (alle Sprachen in einer Datei) |
| `src/build.py` | baut aus Vorlage + Texten `public/` (je Sprache ein Ordner, dazu `sitemap.xml`, `robots.txt`) |
| `public/` | fertige Seite – genau das liegt auf dem Server |
| `public/assets/` | `style.css`, `app.js` (Animationen, Demos), Schrift Comic Neue, Bilder |
| `deploy.sh` | richtet die Seite auf einem Linux-Server ein (Caddy mit automatischem HTTPS, oder nginx + certbot) |

Impressum und Datenschutz liegen **nur auf dem Server** (enthalten persönliche Angaben) und werden von
`deploy.sh` bei einem Update beibehalten.

## Text ändern

1. Text in `src/i18n_*.py` ändern (bei neuen Schlüsseln: in **allen** Sprachen anlegen – `build.py` prüft das).
2. `python3 src/build.py`
3. `public/` im Browser ansehen: `cd public && python3 -m http.server`

## Hochladen

Ordner `website/` auf den Server kopieren und dort `sudo bash deploy.sh` ausführen.
Die Domain muss per A-Eintrag (`@` und `www`) auf den Server zeigen.

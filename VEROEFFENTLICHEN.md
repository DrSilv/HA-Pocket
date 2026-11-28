# HA-Pocket veröffentlichen – Plan

Stand: 25.11.2026. Ziel: Andere können HA-Pocket sicher installieren und bekommen Updates.

## Wo veröffentlichen?

| Weg | Machbar? | Warum |
| --- | --- | --- |
| **GitHub (öffentlich) + Obtainium** | ✅ ja, als Erstes | Einfach, automatische Updates über die App Obtainium |
| **IzzyOnDroid** (F-Droid-Zusatzquelle) | ✅ ja, danach | Nimmt fertige APKs, kein Neubau nötig |
| **F-Droid** (offiziell) | 🟡 später | Baut alles selbst aus dem Quellcode → proot muss aus Quellcode gebaut werden |
| **Google Play** | ❌ nein | Verlangt ab 31.8.2026 `targetSdk 36` (wir brauchen 28) und verbietet Apps, die ausführbaren Code von außerhalb laden. Aus genau diesen Gründen ist auch Termux bei F-Droid statt Play |

Achtung: Google führt eine **Entwickler-Prüfung auch für Apps außerhalb von Play** ein
(ab 30.9.2026 in Brasilien, Indonesien, Singapur, Thailand, ab 2027 weltweit). Dann wird ein
registriertes Konto im Android Developer Console nötig (Vollkonto 25 $, oder kostenloses
„Limited Distribution“-Konto für bis zu 20 Geräte).
**✅ Konto ist vorhanden** (Nutzer hat bereits ein Entwicklerkonto). Offen: HA-Pocket dort mit
Paketname `de.drsilv.hapocket` und dem neuen Release-Signierschlüssel registrieren.

## Phase 1 – Rechtliches & Name (vor dem Öffentlich-Schalten)

- [x] **Lizenz**: Apache-2.0 → `LICENSE`, `NOTICE` (28.11.2026)
- [x] **Fremd-Lizenzen** beigelegt (`THIRD-PARTY-NOTICES.md`, in der App: Hilfe → „Über HA-Pocket & Lizenzen“): proot (GPL-2.0, Quellcode-Link Pflicht), talloc (LGPL),
      zstd-jni (BSD), commons-compress (Apache-2.0) → `THIRD_PARTY.md` + Bildschirm „Lizenzen“ in der App
- [x] **Markenrecht** (Hinweis in README/NOTICE, Logo ohne Haus und ohne „HA“, Hinweis auch in der App unter „Über“): „Home Assistant“ und das Logo gehören der Open Home Foundation.
      Eigener Name + eigenes Icon, Hinweis „inoffiziell, nicht verbunden mit Home Assistant /
      Open Home Foundation“. Home Assistant selbst wird nicht mitgeliefert, sondern beim Start
      vom offiziellen Server geladen (gut so).
- [x] Repo geprüft (28.11.): keine Tokens/Passwörter im Verlauf; private Angaben aus dem Stand entfernt.
      **Offen:** alter Verlauf enthält noch IPs, WLAN-Namen und den Test-Schlüssel → beim Öffentlich-Schalten
      mit frischem Verlauf starten (ein Commit). Vom Nutzer am 28.11. freigegeben – erst beim
      Öffentlich-Schalten ausführen, vorher noch einmal kurz Bescheid sagen.

## Phase 2 – Technik, die vor dem Release fertig sein muss

**Sicherheit & Updates**
- [x] **Geheimer Signier-Schlüssel** in GitHub Secrets, Test-Schlüssel am 28.11. entfernt (früher:
      damit könnte jeder gefälschte Updates bauen). Schlüssel nur in GitHub Secrets.
- [ ] Echte Versionen (`v0.1.0` …) mit Tags, Änderungsliste (`CHANGELOG.md`)
- [ ] proot **aus dem Quellcode bauen** (Android NDK) statt Termux-Binärdateien zu laden

**Einrichtung (erster Start)**
- [ ] Prüfen vor dem Download: arm64, genug Speicher (≥ 3 GB frei), genug RAM (≥ 3 GB)
- [ ] „Nur im WLAN herunterladen“, Fortschrittsbalken, Fortsetzen nach Abbruch (vorhanden – testen)
- [ ] Verständliche Fehlermeldungen statt Rohprotokoll

**Betrieb**
- [ ] **Home-Assistant-Updates:** neue Image-Version erkennen, Update-Knopf, `/config` bleibt erhalten
- [ ] **Backup & Wiederherstellen:** HA-Backups in einen für den Nutzer sichtbaren Ordner
- [ ] Hersteller-Akkusperren abfangen (Samsung, Xiaomi, Huawei …) mit Anleitung pro Marke
      (vgl. dontkillmyapp.com)
- [ ] Knopf „Diagnose exportieren“ (Protokoll als Datei teilen) – keine heimliche Telemetrie
- [ ] Hinweis: HA ist im ganzen WLAN erreichbar → Einrichtung (Konto anlegen) sofort erledigen

**Aussehen**
- [ ] Eigenes Icon, Startbildschirm, Deutsch + Englisch

## Phase 3 – Testen

- [ ] Geschlossene Testgruppe (5–10 Leute) mit verschiedenen Handys (Aufruf steht im README; nicht über
      Google Play möglich, siehe oben – APK über GitHub-Releases):
      Motorola, Samsung, Xiaomi, Pixel; Android 11 bis 16
- [ ] Dauertest: 7 Tage am Stück, Bildschirm aus, Akku-Verhalten, Neustart des Handys
- [ ] Update-Test: alte → neue App-Version und alte → neue HA-Version ohne Datenverlust

## Phase 4 – Veröffentlichen

- [x] Repo öffentlich geschaltet (28.11.2026, neu angelegt mit frischem Verlauf). README deutsch + englisch, Anleitung und „Bekannte Grenzen“ sind fertig (28.11.);
      offen: echte Screenshots, Texte aus `docs/GITHUB-TEXTE.md` eintragen
- [ ] GitHub-Release mit fester Versionsnummer (bisher nur das laufende Release „aktuell“), Anleitung für Obtainium
- [ ] Bei IzzyOnDroid einreichen
- [ ] Vorstellung im Home-Assistant-Forum (Kategorie „Share your Projects“) und auf Reddit
      (r/homeassistant) – ehrlich als Experiment/Beta
- [ ] Fehlermeldungs-Vorlagen auf GitHub (Issue-Templates)

## Phase 5 – Danach

- [ ] F-Droid (reproduzierbarer Bau)
- [ ] Ausbaustufen aus `ROADMAP.md` (Zigbee über ESP32-C6, Bluetooth-Proxy, Akku-Schutz)
- [ ] App (Paketname + Release-Schlüssel) im vorhandenen Entwicklerkonto registrieren, vor dem weltweiten Start 2027

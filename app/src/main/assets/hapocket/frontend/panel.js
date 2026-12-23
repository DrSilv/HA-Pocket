// HA-Pocket: eigene Seite in der Seitenleiste von Home Assistant – die Zentrale für das Gerät, auf dem
// Home Assistant läuft. Drei Bereiche: Übersicht (Zustand, Updates), Display (Standby, Infos unter der
// Uhr, Helligkeit), Zigbee & MQTT (Funkstick, MQTT im Netzwerk mit Benutzern).
// Bewusst ohne Bausteine aus dem HA-Frontend, die erst nachgeladen werden müssten – so läuft die Seite
// mit jeder HA-Version. Farben kommen aus dem Theme, dazu das HA-Pocket-Blau.

// KI-Anbieter für den Sprachassistenten (Einrichtung in ai_setup.py); speech = kann auch hören und sprechen
const AI_PROVIDERS = {
  gemini: { name: "Google Gemini", key: "aistudio.google.com/apikey", speech: true },
  openai: { name: "OpenAI (ChatGPT)", key: "platform.openai.com/api-keys", speech: true },
  claude: { name: "Claude (Anthropic)", key: "console.anthropic.com/settings/keys", speech: false },
  openrouter: { name: "OpenRouter", key: "openrouter.ai/keys", speech: false },
  mistral: { name: "Mistral", key: "console.mistral.ai/api-keys", speech: false },
};
const PIPELINE_NAME = "HA-Pocket";

const TEXT = {
  de: {
    tabs: { overview: "Übersicht", display: "Display", voice: "Sprache", clock: "Wecker", battery: "Akku", zigbee: "Zigbee & MQTT", matter: "Matter", esphome: "ESPHome", remote: "Fernzugriff", backup: "Backup" },
    sub: "Home Assistant auf diesem Gerät",
    ok: "Alles in Ordnung", upd: "Update verfügbar", off: "App antwortet nicht", noStick: "Zigbee-Funkstick getrennt",
    battery: "Akku", charging: "lädt", discharging: "auf Akku", temp: "Akku-Temperatur", free: "Freier Speicher",
    written: "Heute geschrieben", perDay: "Ø pro Tag", stick: "Zigbee-Funkstick", connected: "Verbunden", disconnected: "Getrennt",
    screenTile: "Bildschirm", on: "An", offS: "Aus", standbyS: "Standby",
    updates: "Updates", installed: "installiert", current: "aktuell", install: "Installieren", running: "läuft …",
    appNote: "Das App-Update muss am Gerät einmal bestätigt werden.",
    check: "Nach Updates suchen",
    preview: "Vorschau", previewHint: "So sieht der Standby aus – in echt deutlich dunkler. Antippen weckt den Bildschirm.",
    standby: "Standby",
    standbyHint: "Wirkt im Panel-Modus der App (Knopf „Panel“). Der Bildschirm wird schwarz und ganz dunkel, bleibt aber wach für Berührungen.",
    auto: "Automatisch in den Standby", after: "… nach Minuten ohne Berührung", style: "Anzeige im Standby",
    black: "Nur schwarz", clock: "Gedimmte Uhr", date: "Datum unter der Uhr", now: "Jetzt in den Standby",
    infos: "Infos unter der Uhr",
    infosHint: "Bis zu drei Einträge. Die Beschriftung ist frei wählbar – ohne Beschriftung steht nur der Wert da.",
    entity: "Eintrag suchen (Name oder ID)", label: "Beschriftung", remove: "Entfernen", unknown: "Diesen Eintrag gibt es nicht",
    screen: "Bildschirm", screenOn: "Bildschirm eingeschaltet", brightness: "Helligkeit im Betrieb", keepOn: "Bildschirm bleibt an (ohne Standby)",
    stickHint: "Der ESP32-C6 ist per Bluetooth mit diesem Gerät verbunden. Die Oberfläche von Zigbee2MQTT öffnest du in der App über den Knopf „Zigbee“.",
    restart: "Zigbee2MQTT neu starten",
    mqtt: "MQTT im Netzwerk",
    mqttHint: "Der eingebaute MQTT-Server ist normalerweise nur für dieses Gerät da. Eingeschaltet erreichen ihn auch andere Geräte im WLAN – nur mit Benutzer und Passwort.",
    mqttAllow: "MQTT im Netzwerk erlauben", mqttAddr: "Adresse für andere Geräte", port: "Port 1883", noWifi: "kein WLAN",
    users: "Benutzer", noUsers: "Noch kein Benutzer angelegt.", user: "Benutzername", pass: "Passwort (mind. 8 Zeichen)", addUser: "Benutzer speichern",
    mqttNeed: "Der MQTT-Server gehört zu Zigbee. Richte zuerst Zigbee ein (in der App über „ESP“).",
    saved: "Gespeichert", failed: "Das hat nicht geklappt", sent: "Erledigt",
    wake: "Weckwort",
    wakeHint: "Das Gerät hört auf ein Weckwort – direkt auf dem Gerät, ohne Internet. Es wird nichts aufgezeichnet oder gesendet.",
    wakeOn: "Auf das Weckwort hören", wakeModel: "Weckwort", wakeSens: "Empfindlichkeit",
    sens: { strict: "Streng", normal: "Normal", high: "Empfindlich", max: "Sehr empfindlich" },
    sensHint: "Empfindlicher heißt: Das Gerät reagiert leichter, aber auch öfter aus Versehen.",
    wakeDo: "Beim Weckwort", wakeBeep: "Kurzer Ton", wakeScreen: "Bildschirm wecken (beendet auch den Standby)",
    wakeState: "Zustand", wakeLast: "Zuletzt erkannt", never: "noch nie",
    anim: "Animation", animHint: "Läuft auf dem Bildschirm, sobald das Weckwort erkannt wird – wenn HA-Pocket am Gerät im Vordergrund ist (zum Beispiel im Panel-Modus). Antippen schließt sie.",
    animKind: "Was soll laufen?", animNone: "Nichts", animEclipse: "Eclipse", animCustom: "Eigene Datei",
    animFile: "Eigene Datei", animPick: "Datei wählen …", animTypes: "GIF, WebP, PNG, JPG, MP4 oder WebM, höchstens 15 MB. Videos laufen ohne Ton in Schleife.",
    animNoFile: "noch keine hochgeladen", animRemove: "Entfernen", animTest: "Animation jetzt zeigen",
    animUploading: "Lade hoch …", animUploaded: "Hochgeladen", animHidden: "Am Gerät ist HA-Pocket gerade nicht im Vordergrund – dort einmal öffnen.",
    animShown: "Läuft jetzt am Gerät",
    ownWake: "Eigenes Weckwort", ownWakeHint: "Ein microWakeWord-Modell: die .tflite-Datei und die .json dazu zusammen auswählen – fertige gibt es zum Beispiel bei ESPHome, eigene lassen sich trainieren.",
    ownWakePick: "Hochladen …", ownWakeNone: "noch keins hochgeladen", ownWakeUploaded: "Weckwort hochgeladen und ausgewählt",
    ai: "KI-Assistent", aiHint: "Wohin deine Frage geht. Anbieter wählen, API-Schlüssel einfügen, Modell aussuchen – HA-Pocket richtet den Rest in Home Assistant ein und nutzt ihn als Assistenten „HA-Pocket“. Der Schlüssel bleibt in deinem Home Assistant.",
    aiProvider: "Anbieter", aiKey: "API-Schlüssel", aiKeyKeep: "eingerichtet – leer lassen, um den vorhandenen zu nutzen",
    aiKeyWhere: "Schlüssel gibt es bei", aiModel: "Modell", aiLoad: "Modelle laden", aiLoading: "Frage Modelle ab …",
    aiSetup: "Einrichten", aiWorking: "Richte ein … beim ersten Mal kann das ein paar Minuten dauern", aiDone: "Fertig – der Assistent „HA-Pocket“ ist eingestellt",
    aiRecommended: "empfohlen", aiCurrent: "aktuell",
    aiNoSpeech: "Dieser Anbieter kann nicht hören und sprechen. Dafür zusätzlich Google Gemini oder OpenAI einrichten (unten auswählen).",
    aiUses: "Assistent „HA-Pocket“", aiAnswer: "Antwortet", aiStt: "Hört", aiTts: "Spricht", aiNone: "– nichts –",
    aiNeedStt: "Zum Hören fehlt noch etwas: richte Google Gemini oder OpenAI ein.",
    aiNoPipe: "Noch nicht eingerichtet.", aiCount: "{n} Modelle gefunden",
    cAlarms: "Wecker", cAlarmsHint: "Klingelt auf diesem Gerät – auch ohne Internet und wenn Home Assistant gerade neu startet. Ohne Wochentage klingelt ein Wecker einmal und schaltet sich dann aus.",
    cAdd: "Wecker hinzufügen", cNone: "Noch kein Wecker.", cLabel: "Name (optional)", cNext: "Nächster Wecker", cNoNext: "keiner geplant",
    cDays: ["Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"], cOnce: "einmalig",
    cRing: "Klingeln", cSound: "Ton", cSoundAlarm: "Weckton", cSoundBeep: "Piepen",
    cRamp: "Langsam lauter werden", cRampHint: "Startet leise und wird in dieser Zeit voll laut.", cRampOff: "sofort laut",
    cVol: "Lautstärke", cSnooze: "Schlummern (Minuten)",
    cTest: "Probe (8 s)", cStop: "Klingeln stoppen", cRinging: "Klingelt gerade: {t}", cSnoozeUntil: "Schlummert bis {t}",
    cTimers: "Timer", cTimersHint: "Per Sprache: „Stell einen Timer auf 5 Minuten“, „Wie lange läuft der Timer noch?“, „Brich den Timer ab“. Braucht den Sprachassistenten.",
    cShow: "Laufende Timer oben im Bild zeigen", cTimerSound: "Ton, wenn ein Timer abläuft", cNoTimers: "Gerade läuft kein Timer.",
    cTestTimer: "Timer-Ton probieren",
    mot: "Bewegungsmelder (Kamera)", motHint: "Die Frontkamera erkennt, ob sich etwas bewegt – direkt auf dem Gerät. Es werden keine Bilder gespeichert oder gesendet, Home Assistant bekommt nur „Bewegung ja/nein“.",
    motOn: "Bewegungsmelder an", motSens: "Empfindlichkeit", motLevels: ["sehr wenig", "wenig", "normal", "viel", "sehr viel"],
    motWake: "Bei Bewegung aus dem Standby aufwachen", motState: "Zustand", motNow: "Bewegung", motQuiet: "keine Bewegung", motOff: "aus",
    motPerm: "Die App braucht die Kamera-Erlaubnis: einmal HA-Pocket am Gerät öffnen und „Erlauben“ tippen.",
    motNoCam: "Dieses Gerät hat keine Kamera.", motErr: "Kamera nicht verfügbar ({e}) – neuer Versuch in einer Minute.",
    ws: { off: "Aus", listening: "Hört zu", nomic: "Mikrofon nicht erlaubt", error: "Fehler", starting: "Startet …" },
    wakeMic: "Das Mikrofon ist noch nicht erlaubt. Öffne HA-Pocket einmal am Gerät – Android fragt dann nach der Erlaubnis.",
    voice: "Sprachassistent", voiceHint: "Nach dem Weckwort hört das Gerät deine Frage, gibt sie an den gewählten Assistenten von Home Assistant und spricht die Antwort. Erst ab dem Weckwort verlässt Ton das Gerät – wohin, bestimmt der Assistent (Einstellungen → Sprachassistenten).",
    voiceOn: "Nach dem Weckwort zuhören und antworten", voicePipe: "Assistent", voicePreferred: "Bevorzugter Assistent",
    voiceEnd: "Ende der Frage erkennen", voiceEndHint: "Wie lange nach dem letzten Wort gewartet wird.",
    vad: { default: "Normal", aggressive: "Schnell", relaxed: "Geduldig" },
    voiceState: "Sprachassistent", vs: { off: "Aus", wait: "Verbindet …", idle: "Bereit", listening: "Hört zu", thinking: "Denkt nach", speaking: "Spricht", old: "Braucht eine neuere App" },
    voiceListen: "Jetzt zuhören", voiceListenHint: "Startet eine Frage ohne Weckwort – zum Ausprobieren.", voiceListening: "Das Gerät hört jetzt zu",
    voiceNeedsWake: "Dafür muss „Auf das Weckwort hören“ eingeschaltet sein – nur dann ist das Mikrofon offen.",
    voiceTap: "Unter der Animation steht, was verstanden wurde und was geantwortet wird. Antippen bricht ab; mit dem Weckwort lässt sich eine Antwort auch per Stimme unterbrechen.",
    voiceVol: "Lautstärke", voiceVolHint: "Für Töne und Antworten. Danach gilt wieder die Lautstärke des Geräts.", voiceVolDevice: "Wie am Gerät",
    guard: "Akkuschutz",
    guardHint: "Ein Gerät, das dauerhaft am Ladegerät hängt, steht ständig bei 100 % – das lässt den Akku schnell altern und kann ihn aufblähen. Mit einer schaltbaren Steckdose oder einem USB-Relais am Ladegerät lädt HA-Pocket nur noch zwischen zwei Grenzen.",
    guardOn: "Akkuschutz einschalten", guardEntity: "Steckdose am Ladegerät", guardSearch: "Schalter suchen (Name oder ID)",
    guardLow: "Laden ab", guardHigh: "Laden bis", guardSave: "Speichern",
    guardNow: "Akku jetzt", guardSwitch: "Steckdose",
    phase: { off: "Akkuschutz ist aus", charging: "Lädt bis zur oberen Grenze", discharging: "Läuft auf Akku bis zur unteren Grenze",
             holding: "Wartet", failsafe: "Akkustand unbekannt – zur Sicherheit wird geladen" },
    problem: { switch_unavailable: "Die Steckdose ist gerade nicht erreichbar.",
               on_not_charging: "Die Steckdose ist an, aber das Gerät lädt nicht. Ist es die richtige Steckdose?",
               off_still_charging: "Die Steckdose ist aus, aber das Gerät lädt weiter. Hängt das Ladegerät woanders?" },
    guardNote: "Sicherheit: Ist der Akkustand unbekannt oder die App nicht erreichbar, wird die Steckdose eingeschaltet. Manche Geräte haben zusätzlich einen eigenen Ladeschutz (z. B. Laden nur bis 60 %) – dann liegt die obere Grenze am besten darunter.",
    missing: "Die HA-Pocket-App antwortet nicht. Läuft Home Assistant in HA-Pocket?",
    esp: "ESPHome Builder",
    mat: "Matter (Test)", matHint: "Matter-Geräte mit WLAN direkt in Home Assistant nutzen, ohne Zusatzgerät. Beim ersten Einschalten lädt HA-Pocket den Matter-Server herunter (etwa 210 MB auf dem Gerät), das dauert einige Minuten. Diese Funktion ist neu und noch wenig erprobt.",
    matOn: "Matter-Server einschalten", matState: "Zustand",
    matNoIp6: "Im WLAN wurde keine IPv6-Adresse gefunden. Matter braucht IPv6 im Heimnetz – bitte im Router einschalten.",
    matRam: (mb) => `Das Gerät hat ${mb} MB Arbeitsspeicher. Für Matter werden 4 GB empfohlen – es kann knapp werden.`,
    matHa: "Verbindung mit Home Assistant", matConnect: "Verbinden", matConnecting: "Verbinde …",
    matHaStates: { none: "Noch nicht verbunden", ours: "Verbunden", wait: "Eingerichtet, gerade keine Verbindung", other: "Matter ist schon mit einem anderen Server eingerichtet – das bleibt so." },
    matAdd: "Gerät hinzufügen",
    matAddHint: "Neue Geräte: auf dem Handy in der Home-Assistant-App unter Einstellungen → Geräte & Dienste → „Gerät hinzufügen“ → Matter. Das Handy muss im selben WLAN sein. Hängt das Gerät schon an Google Home, Apple Home oder Alexa, dort „teilen“ und den Code in Home Assistant eingeben. Geräte mit Thread-Funk brauchen zusätzlich einen Thread-Border-Router.",
    matKeep: "Ausschalten hält nur den Server an, angelernte Geräte bleiben gespeichert.",
    espHint: "Eigene Geräte mit ESP32 bauen – direkt auf diesem Gerät, ohne PC. Beim ersten Einschalten lädt HA-Pocket ESPHome herunter (etwa 260 MB), beim ersten Bauen holt ESPHome noch seine Werkzeuge (einige hundert MB). Bauen dauert auf einem Handy ein paar Minuten und braucht viel Arbeitsspeicher – ausschalten, wenn du ihn nicht brauchst.",
    espOn: "ESPHome Builder einschalten", espState: "Zustand",
    espStates: { off: "Aus", installing: "Wird eingerichtet", starting: "Startet …", running: "Läuft", error: "Problem" },
    espOpen: "ESPHome öffnen",
    espOpenHint: "Die Oberfläche von ESPHome lässt sich nur am Gerät selbst öffnen (in der HA-Pocket-App: Knopf „ESP“ → „ESPHome“).",
    espRam: (mb) => `Das Gerät hat ${mb} MB Arbeitsspeicher – Bauen kann knapp werden.`,
    espBuilds: "Per USB flashen",
    espFlashHint: "Das erste Mal kommt die Firmware per Kabel auf den ESP, danach geht es in ESPHome drahtlos („Install“ → „Wirelessly“). In ESPHome zuerst „Install“ → „Manual download“ wählen, dann hier den ESP32-C6 per USB-C anstecken und „Flashen“ drücken. Geht bisher nur mit dem ESP32-C6.",
    espNoBuilds: "Noch keine fertige Firmware. In ESPHome ein Gerät anlegen und bauen.",
    espFlash: "Flashen", espFlashAsk: (n) => `„${n}“ auf den angesteckten ESP32-C6 schreiben? Was bisher darauf war, wird überschrieben.`,
    espFlashing: "Flashen läuft – den Fortschritt zeigt das Protokoll in der HA-Pocket-App.",
    wear: "Speicher schonen", wearHint: "Weniger Schreiben verlängert die Lebensdauer des Gerätespeichers – wichtig für Geräte, die jahrelang durchlaufen.",
    wearCommit: "Datenbank schreiben alle", wearCommitHint: "Home Assistant schreibt normal alle 5 Sekunden. Länger heißt weniger Schreiben; bei einem Absturz fehlen dann höchstens die letzten Sekunden im Verlauf.",
    wearStd: "(Standard)", wearQuiet: "Harmlose Meldungen ausblenden", wearQuietHint: "Meldungen, die ohne Root unter Android immer kommen und nichts bedeuten.",
    wearHidden: (n) => `${n} ausgeblendet seit dem Start`,
    wearStates: { warte: "wird gleich übernommen", aktiv: "aktiv", yaml: "in configuration.yaml festgelegt – bleibt so", nicht_moeglich: "bei dieser Home-Assistant-Version nicht möglich" },
    bak: "Backup", bakHint: "Sichert Einstellungen, Automationen und Verlauf. HA-Pocket macht vor jedem Home-Assistant-Update automatisch eins.",
    bakNow: "Backup jetzt", bakRunning: "Backup läuft …", bakDone: "Backup fertig", bakLast: "Letztes Backup", bakNever: "noch keins",
    bakWhere: "Speicherorte", bakLocal: "nur auf diesem Gerät", bakAuto: "Automatisch",
    bakSched: { never: "aus", daily: "täglich", mon: "wöchentlich", tue: "wöchentlich", wed: "wöchentlich", thu: "wöchentlich", fri: "wöchentlich", sat: "wöchentlich", sun: "wöchentlich", custom_days: "an festen Tagen" },
    bakWarn: "Kein Speicherort außerhalb des Geräts. Geht das Gerät verloren oder kaputt, sind alle Einstellungen weg.",
    bakOk: "Backups gehen auch außer Haus – gut so.",
    bakCloud: "Cloud-Speicher", bakCloudHint: "Am einfachsten: OneDrive. Anmelden, erlauben, fertig – Home Assistant bringt alles mit. Danach unter „Backup-Einstellungen“ OneDrive bei den automatischen Backups anhaken.",
    bakOneDrive: "OneDrive einrichten", bakSettings: "Backup-Einstellungen",
    bakSd: "SD-Karte", bakSdHint: "Backups auf eine microSD-Karte im Gerät. Die Karte muss als „tragbarer Speicher“ eingerichtet sein. Nach dem Einlegen Home Assistant einmal neu starten.",
    bakSdApp: "Karte erkannt", bakSdHa: "Home Assistant kann schreiben", bakSdAgent: "Als Speicherort da",
    bakSdOk: "Alles bereit. Unter „Backup-Einstellungen“ die SD-Karte bei den automatischen Backups anhaken.",
    bakSdNoCard: "Die App findet keine SD-Karte. Ist sie als tragbarer Speicher eingerichtet (nicht als interner)?",
    bakSdRestart: "Karte erkannt, aber noch nicht in Home Assistant eingeblendet. Home Assistant einmal neu starten.",
    bakSdRo: "Karte eingeblendet, aber Home Assistant kann nicht darauf schreiben:",
    yes: "ja", no: "nein",
    rem: "Fernzugriff (Tailscale)",
    remHint: "Home Assistant von unterwegs erreichen – über Tailscale, ohne Portfreigabe am Router und ohne Cloud-Abo. Du brauchst ein kostenloses Tailscale-Konto (oder einen eigenen Headscale-Server) und die Tailscale-App auf dem Handy, mit dem du von unterwegs zugreifst. Auf diesem Gerät ist keine Tailscale-App nötig.",
    remOn: "Fernzugriff einschalten", remState: "Zustand",
    remStates: { off: "Aus", installing: "Wird eingerichtet", starting: "Startet …", needs_login: "Anmeldung nötig", running: "Verbunden", error: "Problem" },
    remAddr: "Adresse von unterwegs", remAddrHint: "In der Home-Assistant-App auf dem Handy als zweite Adresse eintragen.",
    remLogin: "Anmelden", remLoginHint: "Ohne Schlüssel bekommst du einen Link: im Browser öffnen, bei Tailscale anmelden und das Gerät bestätigen. Mit einem Schlüssel (Auth-Key aus der Tailscale-Verwaltung) geht es ohne Link.",
    remKey: "Schlüssel (optional)", remLinkOpen: "Anmelde-Link öffnen", remLinkWait: "Anmeldung läuft …",
    remLogout: "Abmelden", remLogoutAsk: "Dieses Gerät bei Tailscale abmelden? Fernzugriff geht dann erst nach erneuter Anmeldung wieder.",
    remAdv: "Einstellungen", remName: "Gerätename im Tailnet", remServer: "Eigener Server (Headscale)", remServerPh: "leer = Tailscale",
    remSave: "Speichern", remSaved: "Gespeichert – gilt bei der nächsten Anmeldung",
    remSafe: "Aus dem Tailnet erreichbar ist nur Home Assistant (mit Anmeldung). MQTT, Zigbee2MQTT und ESPHome bleiben gesperrt.",
  },
  en: {
    tabs: { overview: "Overview", display: "Display", voice: "Voice", clock: "Alarm & timer", battery: "Battery", zigbee: "Zigbee & MQTT", matter: "Matter", esphome: "ESPHome", remote: "Remote access", backup: "Backup" },
    sub: "Home Assistant on this device",
    ok: "All good", upd: "Update available", off: "App does not answer", noStick: "Zigbee radio disconnected",
    battery: "Battery", charging: "charging", discharging: "on battery", temp: "Battery temperature", free: "Free storage",
    written: "Written today", perDay: "avg per day", stick: "Zigbee radio", connected: "Connected", disconnected: "Disconnected",
    screenTile: "Screen", on: "On", offS: "Off", standbyS: "Standby",
    updates: "Updates", installed: "installed", current: "up to date", install: "Install", running: "running …",
    appNote: "The app update has to be confirmed once on the device.",
    check: "Check for updates",
    preview: "Preview", previewHint: "This is what standby looks like – much darker in reality. A tap wakes the screen.",
    standby: "Standby",
    standbyHint: "Works in the app's panel mode (button “Panel”). The screen turns black and very dim but stays awake for touch.",
    auto: "Go to standby automatically", after: "… after minutes without touch", style: "Standby display",
    black: "Black only", clock: "Dimmed clock", date: "Date below the clock", now: "Standby now",
    infos: "Info below the clock",
    infosHint: "Up to three entities. The label is yours to choose – without a label only the value is shown.",
    entity: "Search entity (name or ID)", label: "Label", remove: "Remove", unknown: "This entity does not exist",
    screen: "Screen", screenOn: "Screen switched on", brightness: "Brightness in use", keepOn: "Keep screen on (no standby)",
    stickHint: "The ESP32-C6 is linked to this device over Bluetooth. Open the Zigbee2MQTT interface in the app with the “Zigbee” button.",
    restart: "Restart Zigbee2MQTT",
    mqtt: "MQTT on the network",
    mqttHint: "The built-in MQTT server normally serves only this device. Switched on, other devices on your Wi-Fi can reach it too – only with user and password.",
    mqttAllow: "Allow MQTT on the network", mqttAddr: "Address for other devices", port: "port 1883", noWifi: "no Wi-Fi",
    users: "Users", noUsers: "No user yet.", user: "User name", pass: "Password (8 characters min.)", addUser: "Save user",
    mqttNeed: "The MQTT server belongs to Zigbee. Set up Zigbee first (in the app via “ESP”).",
    saved: "Saved", failed: "That did not work", sent: "Done",
    wake: "Wake word",
    wakeHint: "The device listens for a wake word – on the device itself, without internet. Nothing is recorded or sent.",
    wakeOn: "Listen for the wake word", wakeModel: "Wake word", wakeSens: "Sensitivity",
    sens: { strict: "Strict", normal: "Normal", high: "Sensitive", max: "Very sensitive" },
    sensHint: "More sensitive means the device reacts more easily, but also more often by mistake.",
    wakeDo: "On wake word", wakeBeep: "Short tone", wakeScreen: "Wake the screen (also ends standby)",
    wakeState: "State", wakeLast: "Last heard", never: "never",
    anim: "Animation", animHint: "Plays on the screen as soon as the wake word is heard – when HA-Pocket is in the foreground on the device (in panel mode, for example). A tap closes it.",
    animKind: "What should play?", animNone: "Nothing", animEclipse: "Eclipse", animCustom: "Own file",
    animFile: "Own file", animPick: "Choose file …", animTypes: "GIF, WebP, PNG, JPG, MP4 or WebM, 15 MB at most. Videos loop without sound.",
    animNoFile: "none uploaded yet", animRemove: "Remove", animTest: "Show animation now",
    animUploading: "Uploading …", animUploaded: "Uploaded", animHidden: "HA-Pocket is not in the foreground on the device right now – open it there once.",
    animShown: "Playing on the device now",
    ownWake: "Own wake word", ownWakeHint: "A microWakeWord model: select the .tflite file and its .json together – ready-made ones come from ESPHome, for example, or train your own.",
    ownWakePick: "Upload …", ownWakeNone: "none uploaded yet", ownWakeUploaded: "Wake word uploaded and selected",
    ai: "AI assistant", aiHint: "Where your question goes. Pick a provider, paste your API key, choose a model – HA-Pocket sets up the rest in Home Assistant and uses it as the “HA-Pocket” assistant. The key stays in your Home Assistant.",
    aiProvider: "Provider", aiKey: "API key", aiKeyKeep: "set up – leave empty to keep the existing one",
    aiKeyWhere: "Get a key at", aiModel: "Model", aiLoad: "Load models", aiLoading: "Fetching models …",
    aiSetup: "Set up", aiWorking: "Setting up … the first time this can take a few minutes", aiDone: "Done – the “HA-Pocket” assistant is set",
    aiRecommended: "recommended", aiCurrent: "current",
    aiNoSpeech: "This provider cannot listen or speak. For that, also set up Google Gemini or OpenAI (choose below).",
    aiUses: "“HA-Pocket” assistant", aiAnswer: "Answers", aiStt: "Listens", aiTts: "Speaks", aiNone: "– none –",
    aiNeedStt: "Listening still needs a provider: set up Google Gemini or OpenAI.",
    aiNoPipe: "Not set up yet.", aiCount: "{n} models found",
    cAlarms: "Alarms", cAlarmsHint: "Rings on this device – even without internet and while Home Assistant restarts. An alarm without weekdays rings once and then switches itself off.",
    cAdd: "Add alarm", cNone: "No alarm yet.", cLabel: "Name (optional)", cNext: "Next alarm", cNoNext: "none planned",
    cDays: ["Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"], cOnce: "once",
    cRing: "Ringing", cSound: "Sound", cSoundAlarm: "Alarm tone", cSoundBeep: "Beeps",
    cRamp: "Get louder slowly", cRampHint: "Starts quietly and reaches full volume within this time.", cRampOff: "full volume",
    cVol: "Volume", cSnooze: "Snooze (minutes)",
    cTest: "Try (8 s)", cStop: "Stop ringing", cRinging: "Ringing now: {t}", cSnoozeUntil: "Snoozing until {t}",
    cTimers: "Timers", cTimersHint: "By voice: “Set a timer for 5 minutes”, “How much time is left?”, “Cancel the timer”. Needs the voice assistant.",
    cShow: "Show running timers on screen", cTimerSound: "Sound when a timer ends", cNoTimers: "No timer running.",
    cTestTimer: "Try timer sound",
    mot: "Motion sensor (camera)", motHint: "The front camera detects movement – right on the device. No pictures are stored or sent; Home Assistant only gets “motion yes/no”.",
    motOn: "Motion sensor on", motSens: "Sensitivity", motLevels: ["very low", "low", "normal", "high", "very high"],
    motWake: "Wake from standby on motion", motState: "State", motNow: "Motion", motQuiet: "no motion", motOff: "off",
    motPerm: "The app needs camera permission: open HA-Pocket on the device once and tap “Allow”.",
    motNoCam: "This device has no camera.", motErr: "Camera not available ({e}) – trying again in a minute.",
    ws: { off: "Off", listening: "Listening", nomic: "Microphone not allowed", error: "Error", starting: "Starting …" },
    wakeMic: "The microphone is not allowed yet. Open HA-Pocket once on the device – Android will then ask for permission.",
    voice: "Voice assistant", voiceHint: "After the wake word the device listens to your question, hands it to the chosen Home Assistant assistant and speaks the answer. Audio only leaves the device after the wake word – where it goes is up to the assistant (Settings → Voice assistants).",
    voiceOn: "Listen and answer after the wake word", voicePipe: "Assistant", voicePreferred: "Preferred assistant",
    voiceEnd: "Finished speaking detection", voiceEndHint: "How long to wait after the last word.",
    vad: { default: "Default", aggressive: "Quick", relaxed: "Patient" },
    voiceState: "Voice assistant", vs: { off: "Off", wait: "Connecting …", idle: "Ready", listening: "Listening", thinking: "Thinking", speaking: "Speaking", old: "Needs a newer app" },
    voiceListen: "Listen now", voiceListenHint: "Starts a question without the wake word – for trying it out.", voiceListening: "The device is listening now",
    voiceNeedsWake: "This needs “Listen for the wake word” switched on – only then is the microphone open.",
    voiceTap: "Below the animation you see what was understood and what is being answered. A tap cancels; saying the wake word interrupts an answer too.",
    voiceVol: "Volume", voiceVolHint: "For tones and answers. Afterwards the device volume applies again.", voiceVolDevice: "As on the device",
    guard: "Battery protection",
    guardHint: "A device that is always on the charger sits at 100 % all the time – that ages the battery quickly and can make it swell. With a switchable plug or USB relay on the charger, HA-Pocket only charges between two limits.",
    guardOn: "Enable battery protection", guardEntity: "Plug on the charger", guardSearch: "Search switch (name or ID)",
    guardLow: "Charge from", guardHigh: "Charge up to", guardSave: "Save",
    guardNow: "Battery now", guardSwitch: "Plug",
    phase: { off: "Battery protection is off", charging: "Charging up to the upper limit", discharging: "Running on battery down to the lower limit",
             holding: "Waiting", failsafe: "Battery level unknown – charging to be safe" },
    problem: { switch_unavailable: "The plug cannot be reached right now.",
               on_not_charging: "The plug is on but the device is not charging. Is it the right plug?",
               off_still_charging: "The plug is off but the device keeps charging. Is the charger plugged in elsewhere?" },
    guardNote: "Safety: if the battery level is unknown or the app cannot be reached, the plug is switched on. Some devices also have their own charge protection (e.g. charging only up to 60 %) – then set the upper limit below that.",
    missing: "The HA-Pocket app does not answer. Is Home Assistant running inside HA-Pocket?",
    esp: "ESPHome Builder",
    mat: "Matter (test)", matHint: "Use Wi-Fi Matter devices directly in Home Assistant, no extra hardware. When first switched on, HA-Pocket downloads the Matter server (about 210 MB on the device), which takes a few minutes. This feature is new and has seen little testing.",
    matOn: "Enable Matter server", matState: "State",
    matNoIp6: "No IPv6 address found on the Wi-Fi. Matter needs IPv6 in your home network – please enable it in the router.",
    matRam: (mb) => `This device has ${mb} MB of memory. 4 GB is recommended for Matter – it may be tight.`,
    matHa: "Connection to Home Assistant", matConnect: "Connect", matConnecting: "Connecting …",
    matHaStates: { none: "Not connected yet", ours: "Connected", wait: "Set up, currently no connection", other: "Matter is already set up with another server – it stays that way." },
    matAdd: "Add a device",
    matAddHint: "New devices: in the Home Assistant app on your phone go to Settings → Devices & services → “Add device” → Matter. The phone must be on the same Wi-Fi. If the device already belongs to Google Home, Apple Home or Alexa, “share” it there and enter the code in Home Assistant. Thread devices also need a Thread border router.",
    matKeep: "Switching off only stops the server; paired devices stay saved.",
    espHint: "Build your own ESP32 devices – right on this device, no PC needed. The first time you switch it on, HA-Pocket downloads ESPHome (about 260 MB); the first build fetches ESPHome's tools (a few hundred MB). Building takes a few minutes on a phone and needs a lot of memory – switch it off when you don't need it.",
    espOn: "Switch on ESPHome Builder", espState: "State",
    espStates: { off: "Off", installing: "Setting up", starting: "Starting …", running: "Running", error: "Problem" },
    espOpen: "Open ESPHome",
    espOpenHint: "The ESPHome interface can only be opened on the device itself (in the HA-Pocket app: button “ESP” → “ESPHome”).",
    espRam: (mb) => `This device has ${mb} MB of memory – building may be tight.`,
    espBuilds: "Flash via USB",
    espFlashHint: "The first time, the firmware goes onto the ESP by cable; after that ESPHome updates it wirelessly (“Install” → “Wirelessly”). In ESPHome choose “Install” → “Manual download” first, then plug the ESP32-C6 into this device via USB-C and press “Flash”. Only the ESP32-C6 is supported so far.",
    espNoBuilds: "No firmware built yet. Create and build a device in ESPHome.",
    espFlash: "Flash", espFlashAsk: (n) => `Write “${n}” to the connected ESP32-C6? Whatever is on it now will be overwritten.`,
    espFlashing: "Flashing – the HA-Pocket app's log shows the progress.",
    wear: "Save storage", wearHint: "Writing less makes the device's storage last longer – important for devices that run for years.",
    wearCommit: "Write database every", wearCommitHint: "Home Assistant normally writes every 5 seconds. Longer means less writing; after a crash at most the last seconds of history are missing.",
    wearStd: "(default)", wearQuiet: "Hide harmless messages", wearQuietHint: "Messages that always appear on Android without root and mean nothing.",
    wearHidden: (n) => `${n} hidden since start`,
    wearStates: { warte: "applied shortly", aktiv: "active", yaml: "set in configuration.yaml – left as is", nicht_moeglich: "not possible with this Home Assistant version" },
    bak: "Backup", bakHint: "Saves settings, automations and history. HA-Pocket makes one automatically before every Home Assistant update.",
    bakNow: "Back up now", bakRunning: "Backing up …", bakDone: "Backup done", bakLast: "Last backup", bakNever: "none yet",
    bakWhere: "Locations", bakLocal: "only on this device", bakAuto: "Automatic",
    bakSched: { never: "off", daily: "daily", mon: "weekly", tue: "weekly", wed: "weekly", thu: "weekly", fri: "weekly", sat: "weekly", sun: "weekly", custom_days: "on set days" },
    bakWarn: "No location outside this device. If the device is lost or broken, all settings are gone.",
    bakOk: "Backups also leave the house – good.",
    bakCloud: "Cloud storage", bakCloudHint: "Easiest: OneDrive. Sign in, allow, done – Home Assistant brings everything it needs. Then tick OneDrive for automatic backups under “Backup settings”.",
    bakOneDrive: "Set up OneDrive", bakSettings: "Backup settings",
    bakSd: "SD card", bakSdHint: "Backups to a microSD card in the device. The card must be set up as “portable storage”. Restart Home Assistant once after inserting it.",
    bakSdApp: "Card found", bakSdHa: "Home Assistant can write", bakSdAgent: "Offered as location",
    bakSdOk: "All set. Tick the SD card for automatic backups under “Backup settings”.",
    bakSdNoCard: "The app finds no SD card. Is it set up as portable storage (not internal)?",
    bakSdRestart: "Card found, but not yet mounted in Home Assistant. Restart Home Assistant once.",
    bakSdRo: "Card mounted, but Home Assistant can't write to it:",
    yes: "yes", no: "no",
    rem: "Remote access (Tailscale)",
    remHint: "Reach Home Assistant from anywhere – via Tailscale, without opening ports on your router and without a cloud subscription. You need a free Tailscale account (or your own Headscale server) and the Tailscale app on the phone you use when you're away. No Tailscale app is needed on this device.",
    remOn: "Switch on remote access", remState: "State",
    remStates: { off: "Off", installing: "Setting up", starting: "Starting …", needs_login: "Sign-in needed", running: "Connected", error: "Problem" },
    remAddr: "Address when away", remAddrHint: "Add it as a second address in the Home Assistant app on your phone.",
    remLogin: "Sign in", remLoginHint: "Without a key you get a link: open it in a browser, sign in to Tailscale and approve the device. With a key (auth key from the Tailscale admin console) no link is needed.",
    remKey: "Key (optional)", remLinkOpen: "Open sign-in link", remLinkWait: "Signing in …",
    remLogout: "Sign out", remLogoutAsk: "Sign this device out of Tailscale? Remote access only works again after signing in again.",
    remAdv: "Settings", remName: "Device name in the tailnet", remServer: "Own server (Headscale)", remServerPh: "empty = Tailscale",
    remSave: "Save", remSaved: "Saved – applies at the next sign-in",
    remSafe: "Only Home Assistant (with its login) is reachable from the tailnet. MQTT, Zigbee2MQTT and ESPHome stay blocked.",
  },
};

const LOGO = `<svg viewBox="0 0 128 128" aria-hidden="true"><rect x="4" y="4" width="120" height="120" rx="28" fill="#fff" opacity=".18"/>
<path d="M24 40 104 32Q110 31.5 110 38V90Q110 96.5 104 96L24 90Q18 89.5 18 83V47Q18 40.5 24 40Z" fill="#1f2937"/>
<path d="M28 45 102 38V90L28 85Z" fill="#fff"/><path d="M33 49 63 46.5V63L33 64.5Z" fill="#18bcf2"/>
<path d="M67 46 97 43.5V61.5L67 63Z" fill="#fbbf24"/><path d="M33 68.5 63 67V83L33 81Z" fill="#18bcf2"/><path d="M67 66.5 97 65V86L67 84Z" fill="#18bcf2"/></svg>`;

const CSS = `
  :host { --hp:#18bcf2; --hp-dark:#0b84b5; display:block; height:100%; overflow:auto; background:var(--primary-background-color);
          color:var(--primary-text-color); font-family:var(--paper-font-body1_-_font-family, Roboto, sans-serif); }
  header { display:flex; align-items:center; gap:4px; height:56px; padding:0 8px; position:sticky; top:0; z-index:3;
           background:var(--app-header-background-color, var(--primary-color)); color:var(--app-header-text-color, #fff); font-size:20px; }
  main { max-width:900px; margin:0 auto; padding:16px 16px 48px; display:grid; gap:16px; }
  .hero { display:flex; align-items:center; gap:16px; padding:20px; border-radius:20px; color:#fff;
          background:linear-gradient(135deg, var(--hp) 0%, var(--hp-dark) 100%); box-shadow:0 6px 20px rgba(11,132,181,.28); flex-wrap:wrap; }
  .hero svg { width:64px; height:64px; flex:none; }
  .hero h1 { margin:0; font-size:24px; font-weight:600; letter-spacing:.2px; }
  .hero p { margin:2px 0 0; opacity:.9; font-size:14px; }
  .hero .grow { flex:1 1 200px; min-width:0; }
  .pill { display:inline-flex; align-items:center; gap:8px; padding:7px 14px; border-radius:999px; background:rgba(255,255,255,.2); font-size:14px; font-weight:500; white-space:nowrap; }
  .pill::before { content:""; width:9px; height:9px; border-radius:50%; background:#7CFFB2; }
  .pill.warn::before { background:#FFD466; } .pill.bad { background:#b3261e; color:#fff; } .pill.bad::before { background:#fff; }
  nav { display:flex; gap:6px; padding:5px; border-radius:26px; background:var(--card-background-color); border:1px solid var(--divider-color); width:fit-content; max-width:100%; box-sizing:border-box; flex-wrap:wrap; }
  nav button { background:none; color:var(--secondary-text-color); border:none; border-radius:999px; padding:9px 18px; font:inherit; font-weight:500; cursor:pointer; white-space:nowrap; }
  nav button[aria-selected=true] { background:var(--hp); color:#fff; }
  @media (max-width:600px) { nav { gap:2px; } nav button { padding:8px 12px; font-size:14px; } }
  .page { display:none; gap:16px; } .page.on { display:grid; }
  .tiles { display:grid; grid-template-columns:repeat(auto-fill, minmax(190px, 1fr)); gap:12px; }
  .tile { display:flex; gap:12px; align-items:center; padding:14px; border-radius:16px; background:var(--card-background-color); border:1px solid var(--divider-color); min-width:0; }
  .tile .ic { width:42px; height:42px; border-radius:12px; display:grid; place-items:center; flex:none; background:rgba(24,188,242,.14); color:var(--hp); }
  .tile .ic.good { background:rgba(67,160,71,.16); color:#43a047; } .tile .ic.bad { background:rgba(219,68,55,.16); color:#db4437; }
  .tile b { display:block; font-size:20px; font-weight:600; line-height:1.2; white-space:nowrap; overflow:hidden; text-overflow:ellipsis; }
  .tile span { display:block; font-size:13px; color:var(--secondary-text-color); line-height:1.3; }
  .tile div { min-width:0; }
  section { background:var(--card-background-color); border:1px solid var(--divider-color); border-radius:16px; padding:18px 20px; }
  h2 { margin:0 0 4px; font-size:18px; font-weight:600; display:flex; align-items:center; gap:8px; }
  h2 ha-icon { color:var(--hp); }
  p.hint { margin:0 0 14px; color:var(--secondary-text-color); font-size:14px; line-height:1.45; }
  .row { display:flex; align-items:center; justify-content:space-between; gap:16px; padding:11px 0; border-top:1px solid var(--divider-color); flex-wrap:wrap; }
  .row.first, .row:first-of-type { border-top:none; }
  .row > span, .row > label:not(.switch) { flex:1 1 200px; min-width:0; }
  .row small { display:block; color:var(--secondary-text-color); font-size:13px; margin-top:2px; }
  input[type=number], input[type=text], input[type=search], input[type=password] { font:inherit; color:inherit; background:var(--secondary-background-color);
      border:1px solid var(--divider-color); border-radius:10px; padding:10px 12px; min-width:0; box-sizing:border-box; }
  input[type=number] { width:88px; text-align:right; }
  select { font:inherit; color:inherit; background:var(--secondary-background-color); border:1px solid var(--divider-color);
      border-radius:10px; padding:10px 12px; max-width:60%; min-width:0; }
  input:focus-visible { outline:2px solid var(--hp); outline-offset:0; }
  input[type=range] { flex:1 1 220px; accent-color:var(--hp); }
  .switch { position:relative; width:46px; height:26px; flex:none; }
  .switch input { opacity:0; width:100%; height:100%; margin:0; cursor:pointer; position:absolute; z-index:1; }
  .switch i { position:absolute; inset:0; border-radius:13px; background:var(--disabled-text-color, #9e9e9e); transition:background .15s; }
  .switch i::after { content:""; position:absolute; top:3px; left:3px; width:20px; height:20px; border-radius:50%; background:#fff; transition:transform .15s; box-shadow:0 1px 3px rgba(0,0,0,.3); }
  .switch input:checked + i { background:var(--hp); }
  .switch input:checked + i::after { transform:translateX(20px); }
  .switch input:focus-visible + i { outline:2px solid var(--hp); outline-offset:2px; }
  .choice { display:flex; gap:8px; flex-wrap:wrap; }
  .choice label { border:1px solid var(--divider-color); border-radius:999px; padding:8px 16px; cursor:pointer; user-select:none; }
  .choice input { position:absolute; opacity:0; pointer-events:none; }
  .choice label:has(input:checked) { border-color:var(--hp); background:rgba(24,188,242,.12); color:var(--hp); font-weight:500; }
  .choice label:has(input:focus-visible) { outline:2px solid var(--hp); }
  button.act { font:inherit; font-weight:500; border:none; border-radius:999px; padding:9px 18px; cursor:pointer; background:var(--hp); color:#fff; }
  button.act.ghost { background:none; color:var(--hp); border:1px solid var(--hp); }
  button.act:disabled { opacity:.5; cursor:default; }
  button.plain { font:inherit; border:none; background:none; color:var(--secondary-text-color); padding:8px; cursor:pointer; border-radius:8px; }
  .item { display:grid; grid-template-columns:minmax(0,1.6fr) minmax(0,1fr) auto; gap:8px; align-items:center; padding:10px 0; border-top:1px solid var(--divider-color); }
  .item:first-of-type { border-top:none; }
  .item small { grid-column:1 / -1; color:var(--secondary-text-color); min-height:1.2em; font-size:13px; }
  .item small.bad, .bad { color:var(--error-color); }
  @media (max-width:560px) { .item { grid-template-columns:minmax(0,1fr) auto; } .item input.lab { grid-column:1 / -1; grid-row:2; } main { padding:12px 12px 48px; } }
  .frame { max-width:520px; margin:4px auto 0; padding:12px; border-radius:22px; background:#1f2937; box-shadow:0 8px 24px rgba(0,0,0,.25); }
  .screen { background:#000; border-radius:10px; aspect-ratio:16 / 10; display:flex; flex-direction:column; align-items:center; justify-content:center;
            overflow:hidden; text-align:center; padding:12px; container-type:size; }
  .screen .t { font-size:24cqh; font-weight:200; line-height:1.1; color:#9a9a9a; }
  .screen .d { font-size:5cqh; color:#858585; }
  .screen .l { font-size:4.6cqh; color:#7a7a7a; margin-top:6cqh; line-height:1.5; white-space:pre-line; }
  .upd { display:flex; align-items:center; gap:12px; padding:12px 0; border-top:1px solid var(--divider-color); flex-wrap:wrap; }
  .upd:first-of-type { border-top:none; }
  .upd .grow { flex:1 1 180px; min-width:0; } .upd b { font-weight:500; } .upd small { display:block; color:var(--secondary-text-color); font-size:13px; }
  .good { color:#43a047; }
  .chips { display:flex; gap:8px; flex-wrap:wrap; padding:4px 0 10px; }
  .chip { display:inline-flex; align-items:center; gap:2px; padding:4px 4px 4px 12px; border-radius:999px; background:var(--secondary-background-color); border:1px solid var(--divider-color); font-size:14px; }
  .form { display:grid; grid-template-columns:minmax(0,1fr) minmax(0,1fr) auto; gap:8px; align-items:center; }
  @media (max-width:560px) { .form { grid-template-columns:minmax(0,1fr); } }
  code { background:var(--secondary-background-color); padding:3px 8px; border-radius:6px; font-size:14px; }
  #msg { position:fixed; left:50%; bottom:20px; transform:translateX(-50%); background:var(--primary-text-color); color:var(--primary-background-color);
         padding:9px 18px; border-radius:999px; opacity:0; transition:opacity .2s; pointer-events:none; font-size:14px; max-width:90vw; z-index:5; }
  #msg.on { opacity:.94; }
  [hidden] { display:none !important; }
`;

class HaPocketPanel extends HTMLElement {
  constructor() {
    super();
    this.attachShadow({ mode: "open" });
    this._items = [];
    this._date = true;
    this._ids = null; // Schlüssel der Erweiterung → entity_id
    this._loaded = false;
    this._mqtt = null;
    this._tab = "overview";
  }

  set hass(hass) {
    this._hass = hass;
    if (!this._built) this._build();
    if (this._menu) this._menu.hass = hass;
    if (!this._loading) { this._loading = true; this._load(); }
    this._sync();
  }
  set narrow(v) { this._narrow = v; if (this._menu) this._menu.narrow = v; }
  set route(_) {}
  set panel(_) {}

  get _t() { return TEXT[(this._hass?.language || "en").startsWith("de") ? "de" : "en"]; }
  _$(sel) { return this.shadowRoot.querySelector(sel); }
  _all(sel) { return this.shadowRoot.querySelectorAll(sel); }

  _build() {
    this._built = true;
    const t = this._t;
    const sw = (id) => `<label class="switch"><input type="checkbox" id="${id}"><i></i></label>`;
    const tile = (id, icon, label) => `<div class="tile"><div class="ic" id="${id}-ic"><ha-icon icon="${icon}"></ha-icon></div>
      <div><b id="${id}">–</b><span id="${id}-s">${label}</span></div></div>`;
    this.shadowRoot.innerHTML = `<style>${CSS}</style>
      <header><span id="menu"></span><span>HA-Pocket</span></header>
      <main>
        <div class="hero">${LOGO}<div class="grow"><h1>HA-Pocket</h1><p id="sub">${t.sub}</p></div><span class="pill" id="pill">…</span></div>
        <nav role="tablist">${Object.entries(t.tabs).map(([k, v]) => `<button role="tab" data-tab="${k}">${v}</button>`).join("")}</nav>

        <div class="page" data-page="overview">
          <div class="tiles">
            ${tile("t-bat", "mdi:battery", t.battery)}${tile("t-temp", "mdi:thermometer", t.temp)}${tile("t-free", "mdi:harddisk", t.free)}
            ${tile("t-wr", "mdi:pencil-outline", t.written)}${tile("t-stick", "mdi:zigbee", t.stick)}${tile("t-scr", "mdi:tablet", t.screenTile)}
          </div>
          <section>
            <h2><ha-icon icon="mdi:update"></ha-icon>${t.updates}</h2>
            <div class="upd"><div class="grow"><b>Home Assistant</b><small id="u-core"></small></div><button class="act" id="u-core-b" hidden>${t.install}</button></div>
            <div class="upd"><div class="grow"><b>HA-Pocket App</b><small id="u-app"></small></div><button class="act" id="u-app-b" hidden>${t.install}</button></div>
            <div class="upd" id="u-z2m-row" hidden><div class="grow"><b>Zigbee2MQTT</b><small id="u-z2m"></small></div><button class="act" id="u-z2m-b" hidden>${t.install}</button></div>
            <div class="upd"><div class="grow"><small>${t.appNote}</small></div><button class="act ghost" id="check">${t.check}</button></div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:sd"></ha-icon>${t.wear}</h2><p class="hint">${t.wearHint}</p>
            <div class="row first"><span>${t.wearCommit}<small id="wr-state"></small></span><div class="choice" id="wr-commit">
              ${[5, 15, 30, 60].map((v) => `<label><input type="radio" name="wrc" value="${v}"><span>${v} s${v === 5 ? " " + t.wearStd : ""}</span></label>`).join("")}</div></div>
            <p class="hint">${t.wearCommitHint}</p>
            <div class="row"><span>${t.wearQuiet}<small id="wr-hidden"></small></span>${sw("wr-quiet")}</div>
            <p class="hint">${t.wearQuietHint}</p>
          </section>
        </div>

        <div class="page" data-page="display">
          <section>
            <h2><ha-icon icon="mdi:sleep"></ha-icon>${t.standby}</h2><p class="hint">${t.standbyHint}</p>
            <div class="frame"><div class="screen"><div class="t" id="pt"></div><div class="d" id="pd"></div><div class="l" id="pl"></div></div></div>
            <p class="hint" style="text-align:center;margin:10px 0 6px">${t.previewHint}</p>
            <div class="row first"><span>${t.auto}</span>${sw("auto")}</div>
            <div class="row"><label for="after">${t.after}</label><input type="number" id="after" min="1" max="120" step="1" inputmode="numeric"></div>
            <div class="row"><span>${t.style}</span><div class="choice">
              <label><input type="radio" name="style" value="black"><span>${t.black}</span></label>
              <label><input type="radio" name="style" value="clock"><span>${t.clock}</span></label></div></div>
            <div class="row"><span>${t.date}</span>${sw("date")}</div>
            <div class="row"><span></span><button class="act" id="now">${t.now}</button></div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:format-list-bulleted"></ha-icon>${t.infos}</h2><p class="hint">${t.infosHint}</p>
            <div id="items"></div><datalist id="all"></datalist>
          </section>
          <section>
            <h2><ha-icon icon="mdi:brightness-6"></ha-icon>${t.screen}</h2>
            <div class="row first"><span>${t.screenOn}</span>${sw("scr")}</div>
            <div class="row"><label for="bright">${t.brightness}</label><input type="range" id="bright" min="1" max="255" step="1"></div>
            <div class="row"><span>${t.keepOn}</span>${sw("keep")}</div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:motion-sensor"></ha-icon>${t.mot}</h2><p class="hint">${t.motHint}</p>
            <p class="bad" id="mo-msg" hidden></p>
            <div class="row first"><span>${t.motOn}</span>${sw("mo-on")}</div>
            <div class="row"><span>${t.motState}</span><b id="mo-state" style="font-weight:500">–</b></div>
            <div class="row"><span>${t.motSens}</span><div class="choice">
              ${t.motLevels.map((v, i) => `<label><input type="radio" name="mo-sens" value="${i + 1}"><span>${v}</span></label>`).join("")}</div></div>
            <div class="row"><span>${t.motWake}</span>${sw("mo-wake")}</div>
          </section>
        </div>

        <div class="page" data-page="voice">
          <section>
            <h2><ha-icon icon="mdi:microphone-message"></ha-icon>${t.wake}</h2><p class="hint">${t.wakeHint}</p>
            <div class="tiles" style="margin-bottom:8px">
              ${tile("w-state", "mdi:microphone", t.wakeState)}${tile("w-last", "mdi:clock-outline", t.wakeLast)}${tile("v-state", "mdi:account-voice", t.voiceState)}
            </div>
            <p class="bad" id="w-mic" hidden>${t.wakeMic}</p>
            <p class="bad" id="w-err" hidden></p>
            <div class="row first"><span>${t.wakeOn}</span>${sw("w-on")}</div>
            <div class="row"><span>${t.wakeModel}</span><div class="choice" id="w-models"></div></div>
            <div class="row"><span>${t.ownWake}<small>${t.ownWakeHint}</small><span id="w-own" style="display:flex;flex-direction:column;gap:4px;margin-top:6px"></span></span>
              <span style="flex:none;display:flex;gap:8px;align-items:center">
                <button class="act ghost" id="w-pick">${t.ownWakePick}</button>
                <input type="file" id="w-input" accept=".tflite,.json" multiple hidden>
              </span></div>
            <div class="row"><span>${t.wakeSens}<small>${t.sensHint}</small></span><div class="choice" id="w-sens">
              ${[["strict", 0.99], ["normal", 0], ["high", 0.9], ["max", 0.8]].map(([k, v]) =>
                `<label><input type="radio" name="w-sens" value="${v}"><span>${t.sens[k]}</span></label>`).join("")}</div></div>
            <div class="row"><span><b style="font-weight:500">${t.wakeDo}</b></span></div>
            <div class="row first"><span>${t.wakeBeep}</span>${sw("w-beep")}</div>
            <div class="row"><span>${t.wakeScreen}</span>${sw("w-wake")}</div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:account-voice"></ha-icon>${t.voice}</h2><p class="hint">${t.voiceHint}</p>
            <p class="bad" id="v-need" hidden>${t.voiceNeedsWake}</p>
            <div class="row first"><span>${t.voiceOn}</span>${sw("v-on")}</div>
            <div class="row"><span>${t.voicePipe}</span><select id="v-pipe"></select></div>
            <div class="row"><span>${t.voiceEnd}<small>${t.voiceEndHint}</small></span><div class="choice" id="v-vad">
              ${["aggressive", "default", "relaxed"].map((k) =>
                `<label><input type="radio" name="v-vad" value="${k}"><span>${t.vad[k]}</span></label>`).join("")}</div></div>
            <div class="row"><span>${t.voiceVol}<small>${t.voiceVolHint}</small></span><div class="choice" id="v-vol">
              ${[-1, 20, 40, 60, 80, 100].map((v) =>
                `<label><input type="radio" name="v-vol" value="${v}"><span>${v < 0 ? t.voiceVolDevice : v + " %"}</span></label>`).join("")}</div></div>
            <div class="row"><span>${t.voiceListen}<small>${t.voiceListenHint}</small></span><button class="act ghost" id="v-listen">${t.voiceListen}</button></div>
            <p class="hint" style="margin:12px 0 0">${t.voiceTap}</p>
          </section>
          <section>
            <h2><ha-icon icon="mdi:robot-outline"></ha-icon>${t.ai}</h2><p class="hint">${t.aiHint}</p>
            <div class="row first"><span>${t.aiProvider}</span><select id="ai-prov">
              ${Object.entries(AI_PROVIDERS).map(([k, p]) => `<option value="${k}">${p.name}</option>`).join("")}</select></div>
            <div class="row"><span>${t.aiKey}<small id="ai-where"></small></span>
              <input type="password" id="ai-key" autocomplete="off" spellcheck="false" style="flex:0 1 260px"></div>
            <div class="row"><span>${t.aiModel}</span>
              <span style="flex:none;display:flex;gap:8px;align-items:center;flex-wrap:wrap;justify-content:flex-end">
                <select id="ai-model" style="max-width:260px" disabled></select>
                <button class="act ghost" id="ai-load">${t.aiLoad}</button></span></div>
            <p class="hint" id="ai-nospeech" hidden style="margin:8px 0 0">${t.aiNoSpeech}</p>
            <div class="row"><span></span><button class="act" id="ai-setup" disabled>${t.aiSetup}</button></div>
            <div class="row"><span><b style="font-weight:500">${t.aiUses}</b><small id="ai-pipe-state"></small></span></div>
            <div class="row first"><span>${t.aiAnswer}</span><select id="ai-conv" style="max-width:260px"></select></div>
            <div class="row"><span>${t.aiStt}</span><select id="ai-stt" style="max-width:260px"></select></div>
            <div class="row"><span>${t.aiTts}</span><select id="ai-tts" style="max-width:260px"></select></div>
            <p class="bad" id="ai-need-stt" hidden>${t.aiNeedStt}</p>
          </section>
          <section>
            <h2><ha-icon icon="mdi:creation"></ha-icon>${t.anim}</h2><p class="hint">${t.animHint}</p>
            <div class="row first"><span>${t.animKind}</span><div class="choice" id="w-anim">
              ${[["none", t.animNone], ["eclipse", t.animEclipse], ["custom", t.animCustom]].map(([k, v]) =>
                `<label><input type="radio" name="w-anim" value="${k}"><span>${v}</span></label>`).join("")}</div></div>
            <div class="row"><span>${t.animFile}<small id="a-file"></small><small>${t.animTypes}</small></span>
              <span style="flex:none;display:flex;gap:8px;align-items:center">
                <button class="plain" id="a-remove" hidden>${t.animRemove}</button>
                <button class="act ghost" id="a-pick">${t.animPick}</button>
                <input type="file" id="a-input" accept=".gif,.webp,.png,.jpg,.jpeg,.mp4,.webm,image/gif,image/webp,image/png,image/jpeg,video/mp4,video/webm" hidden>
              </span></div>
            <div class="row"><span></span><button class="act" id="a-test">${t.animTest}</button></div>
          </section>
        </div>

        <div class="page" data-page="clock">
          <section>
            <h2><ha-icon icon="mdi:alarm"></ha-icon>${t.cAlarms}</h2><p class="hint">${t.cAlarmsHint}</p>
            <div class="row first"><span>${t.cNext}</span><b id="c-next" style="font-weight:500">–</b></div>
            <div id="c-alarms" style="display:flex;flex-direction:column;gap:10px;margin-top:10px"></div>
            <div class="row"><span></span><button class="act ghost" id="c-add">${t.cAdd}</button></div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:bell-ring-outline"></ha-icon>${t.cRing}</h2>
            <p class="bad" id="c-ringing" hidden></p>
            <div class="row first"><span>${t.cSound}</span><div class="choice">
              <label><input type="radio" name="c-sound" value="alarm"><span>${t.cSoundAlarm}</span></label>
              <label><input type="radio" name="c-sound" value="beep"><span>${t.cSoundBeep}</span></label></div></div>
            <div class="row"><span>${t.cRamp}<small>${t.cRampHint}</small></span><div class="choice">
              ${[0, 15, 30, 60, 120].map((v) => `<label><input type="radio" name="c-ramp" value="${v}"><span>${v ? v + " s" : t.cRampOff}</span></label>`).join("")}</div></div>
            <div class="row"><label for="c-vol">${t.cVol} <span id="c-vol-v"></span></label><input type="range" id="c-vol" min="10" max="100" step="5"></div>
            <div class="row"><label for="c-snooze">${t.cSnooze}</label><input type="number" id="c-snooze" min="1" max="60" step="1" inputmode="numeric"></div>
            <div class="row"><span></span><span style="flex:none;display:flex;gap:8px;flex-wrap:wrap;justify-content:flex-end">
              <button class="act ghost" id="c-test">${t.cTest}</button><button class="act" id="c-stop" hidden>${t.cStop}</button></span></div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:timer-outline"></ha-icon>${t.cTimers}</h2><p class="hint">${t.cTimersHint}</p>
            <div id="c-timers" style="display:flex;flex-direction:column;gap:6px"></div>
            <div class="row first"><span>${t.cShow}</span>${sw("c-show")}</div>
            <div class="row"><span>${t.cTimerSound}</span>${sw("c-tsound")}</div>
            <div class="row"><span></span><button class="act ghost" id="c-ttest">${t.cTestTimer}</button></div>
          </section>
        </div>

        <div class="page" data-page="battery">
          <section>
            <h2><ha-icon icon="mdi:battery-heart-variant"></ha-icon>${t.guard}</h2><p class="hint">${t.guardHint}</p>
            <div class="tiles" style="margin-bottom:8px">
              ${tile("g-level", "mdi:battery", t.guardNow)}${tile("g-sw", "mdi:power-socket-de", t.guardSwitch)}
            </div>
            <p id="g-phase" style="margin:6px 0 2px;font-weight:500"></p>
            <p class="bad" id="g-problem" hidden></p>
            <div class="row first"><span>${t.guardOn}</span>${sw("g-on")}</div>
            <div class="row"><label for="g-entity">${t.guardEntity}</label>
              <input type="search" id="g-entity" list="switches" placeholder="${t.guardSearch}" style="flex:1 1 260px"></div>
            <div class="row"><label for="g-low">${t.guardLow}</label><span style="flex:none"><input type="number" id="g-low" min="5" max="80" step="5" inputmode="numeric"> %</span></div>
            <div class="row"><label for="g-high">${t.guardHigh}</label><span style="flex:none"><input type="number" id="g-high" min="20" max="100" step="5" inputmode="numeric"> %</span></div>
            <div class="row"><span><small id="g-name"></small></span><button class="act" id="g-save">${t.guardSave}</button></div>
            <p class="hint" style="margin:12px 0 0">${t.guardNote}</p>
            <datalist id="switches"></datalist>
          </section>
        </div>

        <div class="page" data-page="zigbee">
          <section>
            <h2><ha-icon icon="mdi:zigbee"></ha-icon>${t.stick}</h2><p class="hint">${t.stickHint}</p>
            <div class="row first"><span id="z-state">–</span><button class="act ghost" id="restart">${t.restart}</button></div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:lan"></ha-icon>${t.mqtt}</h2><p class="hint">${t.mqttHint}</p>
            <p class="bad" id="m-need" hidden>${t.mqttNeed}</p>
            <div id="m-body">
              <div class="row first"><span>${t.mqttAllow}</span>${sw("m-lan")}</div>
              <div class="row" id="m-addr-row"><span>${t.mqttAddr}</span><span id="m-addr" style="flex:0 1 auto"></span></div>
              <div class="row"><span><b style="font-weight:500">${t.users}</b></span></div>
              <div class="chips" id="m-users"></div>
              <form class="form" id="m-form" autocomplete="off">
                <input type="text" id="m-name" placeholder="${t.user}" aria-label="${t.user}" autocomplete="off" maxlength="64">
                <input type="password" id="m-pass" placeholder="${t.pass}" aria-label="${t.pass}" autocomplete="new-password" minlength="8" maxlength="128">
                <button class="act" type="submit">${t.addUser}</button>
              </form>
            </div>
          </section>
        </div>

        <div class="page" data-page="matter">
          <section>
            <h2><ha-icon icon="mdi:home-automation"></ha-icon>${t.mat}</h2><p class="hint">${t.matHint}</p>
            <div class="row first"><span>${t.matOn}</span>${sw("mt-on")}</div>
            <div class="row"><span>${t.matState}<small id="mt-detail"></small></span><b id="mt-state" style="font-weight:500">–</b></div>
            <p class="bad" id="mt-ip6" hidden>${t.matNoIp6}</p>
            <p class="bad" id="mt-ram" hidden></p>
            <div class="row"><span>${t.matHa}<small id="mt-ha"></small></span><button class="act" id="mt-connect">${t.matConnect}</button></div>
            <p class="hint" style="margin:12px 0 0">${t.matKeep}</p>
          </section>
          <section>
            <h2><ha-icon icon="mdi:plus-circle-outline"></ha-icon>${t.matAdd}</h2><p class="hint">${t.matAddHint}</p>
          </section>
        </div>

        <div class="page" data-page="esphome">
          <section>
            <h2><ha-icon icon="mdi:chip"></ha-icon>${t.esp}</h2><p class="hint">${t.espHint}</p>
            <div class="row first"><span>${t.espOn}</span>${sw("e-on")}</div>
            <div class="row"><span>${t.espState}<small id="e-detail"></small></span><b id="e-state" style="font-weight:500">–</b></div>
            <p class="bad" id="e-ram" hidden></p>
            <div class="row"><span><small id="e-open-hint"></small></span><button class="act" id="e-open">${t.espOpen}</button></div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:usb"></ha-icon>${t.espBuilds}</h2><p class="hint">${t.espFlashHint}</p>
            <div id="e-builds"></div>
          </section>
        </div>

        <div class="page" data-page="remote">
          <section>
            <h2><ha-icon icon="mdi:earth"></ha-icon>${t.rem}</h2><p class="hint">${t.remHint}</p>
            <div class="row first"><span>${t.remOn}</span>${sw("r-on")}</div>
            <div class="row"><span>${t.remState}<small id="r-detail"></small></span><b id="r-state" style="font-weight:500">–</b></div>
            <div class="row" id="r-addr-row" hidden><span>${t.remAddr}<small>${t.remAddrHint}</small></span><b id="r-addr" style="font-weight:500;user-select:all"></b></div>
            <p class="hint" id="r-safe" hidden>${t.remSafe}</p>
          </section>
          <section id="r-login-box" hidden>
            <h2><ha-icon icon="mdi:login"></ha-icon>${t.remLogin}</h2><p class="hint">${t.remLoginHint}</p>
            <div class="row first"><span><input type="password" id="r-key" placeholder="${t.remKey}" aria-label="${t.remKey}" autocomplete="off" maxlength="200" style="width:100%"></span>
              <button class="act" id="r-login">${t.remLogin}</button></div>
            <div class="row" id="r-link-row" hidden><span><small id="r-link-text"></small></span><a class="act" id="r-link" target="_blank" rel="noopener" href="#">${t.remLinkOpen}</a></div>
            <p class="bad" id="r-err" hidden></p>
          </section>
          <section>
            <h2><ha-icon icon="mdi:cog"></ha-icon>${t.remAdv}</h2>
            <div class="row first"><span>${t.remName}</span><input type="text" id="r-host" maxlength="63" autocomplete="off" aria-label="${t.remName}"></div>
            <div class="row"><span>${t.remServer}</span><input type="text" id="r-server" maxlength="200" autocomplete="off" placeholder="${t.remServerPh}" aria-label="${t.remServer}"></div>
            <div class="row"><span></span><span><button class="act ghost" id="r-save">${t.remSave}</button> <button class="act ghost" id="r-logout">${t.remLogout}</button></span></div>
          </section>
        </div>

        <div class="page" data-page="backup">
          <section>
            <h2><ha-icon icon="mdi:backup-restore"></ha-icon>${t.bak}</h2><p class="hint">${t.bakHint}</p>
            <div class="row first"><span>${t.bakLast}</span><b id="b-last" style="font-weight:500">–</b></div>
            <div class="row"><span>${t.bakWhere}</span><b id="b-where" style="font-weight:500">–</b></div>
            <div class="row"><span>${t.bakAuto}</span><b id="b-auto" style="font-weight:500">–</b></div>
            <p class="bad" id="b-warn" hidden>${t.bakWarn}</p>
            <p class="hint" id="b-ok" hidden>${t.bakOk}</p>
            <div class="row"><span></span><button class="act" id="b-now">${t.bakNow}</button></div>
          </section>
          <section>
            <h2><ha-icon icon="mdi:sd"></ha-icon>${t.bakSd}</h2><p class="hint">${t.bakSdHint}</p>
            <div class="row first"><span>${t.bakSdApp}</span><b id="b-sd-app" style="font-weight:500">–</b></div>
            <div class="row"><span>${t.bakSdHa}</span><b id="b-sd-ha" style="font-weight:500">–</b></div>
            <div class="row"><span>${t.bakSdAgent}</span><b id="b-sd-agent" style="font-weight:500">–</b></div>
            <p class="hint" id="b-sd-msg"></p>
          </section>
          <section>
            <h2><ha-icon icon="mdi:cloud-upload"></ha-icon>${t.bakCloud}</h2><p class="hint">${t.bakCloudHint}</p>
            <div class="row first"><span></span><span><button class="act" id="b-od">${t.bakOneDrive}</button> <button class="act ghost" id="b-set">${t.bakSettings}</button></span></div>
          </section>
        </div>
      </main>
      <div id="msg" role="status"></div>`;

    // Menüknopf für die Seitenleiste (auf schmalen Bildschirmen); gehört zur Grundausstattung des Frontends
    this._menu = document.createElement("ha-menu-button");
    this._menu.hass = this._hass; this._menu.narrow = this._narrow;
    this._$("#menu").appendChild(this._menu);

    this._all("nav button").forEach((b) => b.addEventListener("click", () => this._show(b.dataset.tab)));
    try { this._tab = sessionStorage.getItem("hapocket-tab") || "overview"; } catch (e) { /* egal */ }
    this._show(this._tab);

    const itemsBox = this._$("#items");
    for (let i = 0; i < 3; i++) {
      const row = document.createElement("div");
      row.className = "item";
      row.innerHTML = `<input type="search" class="ent" list="all" placeholder="${t.entity}" aria-label="${t.entity} ${i + 1}">
        <input type="text" class="lab" maxlength="24" placeholder="${t.label}" aria-label="${t.label} ${i + 1}">
        <button class="plain" title="${t.remove}" aria-label="${t.remove}">✕</button><small></small>`;
      const [ent, lab, del] = row.querySelectorAll("input, button");
      ent.addEventListener("change", () => this._itemsChanged());
      lab.addEventListener("input", () => this._itemsChanged(600));
      del.addEventListener("click", () => { ent.value = ""; lab.value = ""; this._itemsChanged(); });
      itemsBox.appendChild(row);
    }

    const onoff = (e) => (e.target.checked ? "turn_on" : "turn_off");
    this._$("#auto").addEventListener("change", (e) => this._call("switch", onoff(e), "standby_auto"));
    this._$("#keep").addEventListener("change", (e) => this._call("switch", onoff(e), "screen_keep_on"));
    this._$("#scr").addEventListener("change", (e) => this._call("light", onoff(e), "screen"));
    this._$("#after").addEventListener("change", (e) => {
      const v = Math.min(120, Math.max(1, parseInt(e.target.value, 10) || 1));
      e.target.value = v;
      this._call("number", "set_value", "standby_after", { value: v });
    });
    this._all("input[name=style]").forEach((r) =>
      r.addEventListener("change", () => { this._call("select", "select_option", "standby_style", { option: r.value }); this._preview(); }));
    this._$("#date").addEventListener("change", (e) => { this._date = e.target.checked; this._save(); this._preview(); });
    this._$("#now").addEventListener("click", () => this._call("switch", "turn_on", "standby", {}, t.sent));
    this._$("#bright").addEventListener("change", (e) => this._call("light", "turn_on", "screen", { brightness: parseInt(e.target.value, 10) }));
    this._$("#check").addEventListener("click", () => this._call("button", "press", "check_update", {}, t.sent));
    this._$("#restart").addEventListener("click", () => this._call("button", "press", "restart_zigbee", {}, t.sent));
    this._$("#u-core-b").addEventListener("click", () => this._call("update", "install", "core_update", {}, t.sent));
    this._$("#u-app-b").addEventListener("click", () => this._call("update", "install", "app_update", {}, t.sent));
    this._$("#u-z2m-b").addEventListener("click", () => this._call("update", "install", "z2m_update", {}, t.sent));
    this._$("#m-lan").addEventListener("change", (e) => this._mqttCall({ type: "hapocket/mqtt/set", lan: e.target.checked }));
    this._$("#e-on").addEventListener("change", (e) => this._espCall({ type: "hapocket/esphome/set", on: e.target.checked }));
    this._$("#mt-on").addEventListener("change", (e) => this._matCall({ type: "hapocket/matter/set", on: e.target.checked }));
    this._$("#mt-connect").addEventListener("click", () => this._matConnect());
    this._all('input[name="wrc"]').forEach((r) => r.addEventListener("change", () => this._wearCall({ type: "hapocket/wear/set", commit: Number(r.value) })));
    this._$("#wr-quiet").addEventListener("change", (e) => this._wearCall({ type: "hapocket/wear/set", quiet: e.target.checked }));
    this._$("#b-now").addEventListener("click", () => this._bakNow());
    this._$("#b-od").addEventListener("click", () => this._go("/config/integrations/dashboard/add?domain=onedrive"));
    this._$("#b-set").addEventListener("click", () => this._go("/config/backup/settings"));
    this._$("#r-on").addEventListener("change", (e) => this._remCall({ type: "hapocket/remote/set", on: e.target.checked }));
    this._$("#r-login").addEventListener("click", () => {
      const key = this._$("#r-key").value.trim();
      this._remCall(key ? { type: "hapocket/remote/login", key } : { type: "hapocket/remote/login" }).then((ok) => { if (ok) this._$("#r-key").value = ""; });
    });
    ["#r-host", "#r-server"].forEach((id) => this._$(id).addEventListener("input", (e) => { e.target.dataset.touched = "1"; }));
    this._$("#r-save").addEventListener("click", () => {
      ["#r-host", "#r-server"].forEach((id) => delete this._$(id).dataset.touched);
      this._remCall({ type: "hapocket/remote/set", hostname: this._$("#r-host").value.trim(), server: this._$("#r-server").value.trim() }, false, this._t.remSaved);
    });
    this._$("#r-logout").addEventListener("click", () => {
      if (window.confirm(this._t.remLogoutAsk)) this._remCall({ type: "hapocket/remote/logout" });
    });
    this._$("#e-open").addEventListener("click", () => {
      // Die Oberfläche lauscht nur auf 127.0.0.1 – erreichbar also nur in der App auf dem Gerät selbst
      if (this._onDevice()) window.location.href = "http://127.0.0.1:6052/";
      else this._toast(this._t.espOpenHint);
    });
    this._$("#g-save").addEventListener("click", () => this._guardSave());
    this._$("#w-on").addEventListener("change", (e) => this._wakeCall({ enabled: e.target.checked }));
    this._$("#v-on").addEventListener("change", (e) => this._wakeCall({ voice: e.target.checked }));
    this._$("#v-pipe").addEventListener("change", (e) => this._voiceSelect("pipeline", e.target.value));
    this._all("input[name=v-vol]").forEach((r) => r.addEventListener("change", () => this._wakeCall({ volume: parseInt(r.value, 10) })));
    this._all("input[name=v-vad]").forEach((r) => r.addEventListener("change", () => this._voiceSelect("vad_sensitivity", r.value)));
    this._$("#v-listen").addEventListener("click", async () => {
      try { await this._hass.callWS({ type: "hapocket/voice/listen" }); this._toast(this._t.voiceListening); this._wakeCall(null, true); }
      catch (err) { this._toast(err?.message || this._t.failed); }
    });
    this._all("input[name=w-anim]").forEach((r) => r.addEventListener("change", () => this._wakeCall({ anim: r.value })));
    this._$("#a-pick").addEventListener("click", () => this._$("#a-input").click());
    this._$("#w-pick").addEventListener("click", () => this._$("#w-input").click());
    this._$("#ai-prov").addEventListener("change", () => this._aiProvider());
    this._$("#ai-key").addEventListener("input", () => { this._$("#ai-model").disabled = true; this._$("#ai-setup").disabled = true; });
    this._$("#ai-load").addEventListener("click", () => this._aiModels());
    this._$("#ai-setup").addEventListener("click", () => this._aiSetup());
    for (const k of ["conv", "stt", "tts"]) this._$(`#ai-${k}`).addEventListener("change", () => this._aiPipeline({}));
    this._$("#w-input").addEventListener("change", (e) => { const files = [...e.target.files]; e.target.value = ""; if (files.length) this._ownWakeUpload(files); });
    this._$("#a-input").addEventListener("change", (e) => { const file = e.target.files[0]; e.target.value = ""; if (file) this._animUpload(file); });
    this._$("#a-remove").addEventListener("click", () => this._animRemove());
    this._$("#a-test").addEventListener("click", () => this._animTest());
    this._$("#w-beep").addEventListener("change", (e) => this._wakeCall({ beep: e.target.checked }));
    this._$("#w-wake").addEventListener("change", (e) => this._wakeCall({ wake: e.target.checked }));
    this._all("input[name=w-sens]").forEach((r) => r.addEventListener("change", () => this._wakeCall({ cutoff: parseFloat(r.value) })));
    this._$("#g-on").addEventListener("change", () => this._guardSave());
    this._$("#mo-on").addEventListener("change", (e) => this._motionCall({ type: "hapocket/motion/set", enabled: e.target.checked }));
    this._$("#mo-wake").addEventListener("change", (e) => this._motionCall({ type: "hapocket/motion/set", wake: e.target.checked }));
    this._all("input[name=mo-sens]").forEach((r) => r.addEventListener("change", () => this._motionCall({ type: "hapocket/motion/set", sensitivity: parseInt(r.value, 10) })));
    this._all("input[name=c-sound]").forEach((r) => r.addEventListener("change", () => this._clockCall({ type: "hapocket/clock/set", sound: r.value })));
    this._all("input[name=c-ramp]").forEach((r) => r.addEventListener("change", () => this._clockCall({ type: "hapocket/clock/set", ramp: parseInt(r.value, 10) })));
    this._$("#c-vol").addEventListener("input", (e) => { this._$("#c-vol-v").textContent = e.target.value + " %"; });
    this._$("#c-vol").addEventListener("change", (e) => this._clockCall({ type: "hapocket/clock/set", volume: parseInt(e.target.value, 10) }));
    this._$("#c-snooze").addEventListener("change", (e) => {
      const v = Math.min(60, Math.max(1, parseInt(e.target.value, 10) || 9)); e.target.value = v;
      this._clockCall({ type: "hapocket/clock/set", snooze: v });
    });
    this._$("#c-show").addEventListener("change", (e) => this._clockCall({ type: "hapocket/clock/set", timer_show: e.target.checked }));
    this._$("#c-tsound").addEventListener("change", (e) => this._clockCall({ type: "hapocket/clock/set", timer_sound: e.target.checked }));
    this._$("#c-test").addEventListener("click", () => this._clockCall({ type: "hapocket/clock/action", action: "test_alarm" }));
    this._$("#c-ttest").addEventListener("click", () => this._clockCall({ type: "hapocket/clock/action", action: "test_timer" }));
    this._$("#c-stop").addEventListener("click", () => this._clockCall({ type: "hapocket/clock/action", action: "stop" }));
    this._$("#c-add").addEventListener("click", () => {
      const list = this._alarms || [];
      if (list.length >= 10) return;
      const id = Math.max(0, ...list.map((a) => a.id)) + 1;
      list.push({ id, hour: 7, minute: 0, days: 31, label: "", enabled: true });
      this._alarms = list; this._clockRenderAlarms(); this._clockSaveAlarms(0);
    });
    this._$("#g-entity").addEventListener("input", () => this._guardName());
    this._$("#m-form").addEventListener("submit", (e) => {
      e.preventDefault();
      const name = this._$("#m-name").value.trim(), password = this._$("#m-pass").value;
      if (!name || password.length < 8) { this._toast(t.pass); return; }
      this._mqttCall({ type: "hapocket/mqtt/user", name, password }).then((ok) => { if (ok) { this._$("#m-name").value = ""; this._$("#m-pass").value = ""; } });
    });
    this._clock = setInterval(() => this._preview(), 10000);
  }

  disconnectedCallback() { clearInterval(this._clock); clearInterval(this._clockPoll); }
  connectedCallback() { if (this._built) { clearInterval(this._clock); this._clock = setInterval(() => this._preview(), 10000); } }

  _show(tab) {
    if (!TEXT.de.tabs[tab]) tab = "overview";
    this._tab = tab;
    try { sessionStorage.setItem("hapocket-tab", tab); } catch (e) { /* egal */ }
    this._all("nav button").forEach((b) => b.setAttribute("aria-selected", String(b.dataset.tab === tab)));
    this._all(".page").forEach((p) => p.classList.toggle("on", p.dataset.page === tab));
    if (tab === "zigbee" && this._hass) this._mqttCall({ type: "hapocket/mqtt/get" }, true);
    if (tab === "battery" && this._hass) this._guardLoad();
    if (tab === "voice" && this._hass) this._wakeLoad();
    clearInterval(this._clockPoll);
    if (tab === "esphome" && this._hass) {
      this._espCall({ type: "hapocket/esphome/get" }, true);
      this._clockPoll = setInterval(() => { if (this.isConnected) this._espCall({ type: "hapocket/esphome/get" }, true); }, 4000);
    }
    if (tab === "matter" && this._hass) {
      this._matCall({ type: "hapocket/matter/get" }, true);
      this._clockPoll = setInterval(() => { if (this.isConnected) this._matCall({ type: "hapocket/matter/get" }, true); }, 4000);
    }
    if (tab === "backup" && this._hass) this._bakCall(true);
    if (tab === "overview" && this._hass) this._wearCall({ type: "hapocket/wear/get" }, true);
    if (tab === "remote" && this._hass) {
      this._remCall({ type: "hapocket/remote/get" }, true);
      this._clockPoll = setInterval(() => { if (this.isConnected) this._remCall({ type: "hapocket/remote/get" }, true); }, 3000);
    }
    if (tab === "display" && this._hass) {
      this._motionCall({ type: "hapocket/motion/get" }, true);
      this._clockPoll = setInterval(() => { if (this.isConnected) this._motionCall({ type: "hapocket/motion/get" }, true); }, 5000);
    }
    if (tab === "clock" && this._hass) {
      this._clockCall({ type: "hapocket/clock/get" }, true);
      this._clockPoll = setInterval(() => { if (this.isConnected) this._clockCall({ type: "hapocket/clock/get" }, true); }, 5000);
    }
  }

  // --- Bewegungsmelder -------------------------------------------------------------------------------
  async _motionCall(msg, quiet = false) {
    try {
      const m = await this._hass.callWS(msg);
      const t = this._t;
      this._$("#mo-on").checked = !!m.enabled; this._$("#mo-wake").checked = !!m.wake;
      this._all("input[name=mo-sens]").forEach((r) => { r.checked = r.value === String(m.sensitivity); });
      this._$("#mo-state").textContent = !m.enabled ? t.motOff : m.running ? (m.motion ? t.motNow : t.motQuiet) : "–";
      const box = this._$("#mo-msg");
      const text = !m.available ? t.motNoCam : m.enabled && !m.permission ? t.motPerm : m.enabled && m.error ? t.motErr.replace("{e}", m.error) : "";
      box.hidden = !text; box.textContent = text;
      if (!quiet) this._toast(t.saved);
    } catch (err) { if (!quiet) this._toast(err?.message || this._t.failed); }
  }

  // --- Wecker und Timer ------------------------------------------------------------------------------
  async _clockCall(msg, quiet = false) {
    try {
      const st = await this._hass.callWS(msg);
      this._clockRender(st);
      if (!quiet && msg.type !== "hapocket/clock/get") this._toast(this._t.saved);
      return true;
    } catch (err) {
      if (!quiet) this._toast(err?.message || this._t.failed);
      return false;
    }
  }

  _clockRender(st) {
    if (!st) return;
    const t = this._t, lang = this._hass?.language || "en";
    const fmtTime = (sec) => new Date(sec * 1000).toLocaleString(lang, { weekday: "short", hour: "2-digit", minute: "2-digit", hour12: false });
    this._$("#c-next").textContent = st.next_alarm ? fmtTime(st.next_alarm) : t.cNoNext;
    const ring = this._$("#c-ringing");
    ring.hidden = !st.ringing && !st.snooze_until;
    ring.textContent = st.ringing ? t.cRinging.replace("{t}", st.ringing) : st.snooze_until ? t.cSnoozeUntil.replace("{t}", fmtTime(st.snooze_until)) : "";
    this._$("#c-stop").hidden = !st.ringing;
    const set = (name, v) => this._all(`input[name=${name}]`).forEach((r) => { r.checked = r.value === String(v); });
    set("c-sound", st.sound); set("c-ramp", st.ramp);
    const vol = this._$("#c-vol");
    if (this.shadowRoot.activeElement !== vol) { vol.value = st.volume; this._$("#c-vol-v").textContent = st.volume + " %"; }
    const sn = this._$("#c-snooze"); if (this.shadowRoot.activeElement !== sn) sn.value = st.snooze;
    this._$("#c-show").checked = !!st.timer_show; this._$("#c-tsound").checked = !!st.timer_sound;
    // Timer
    const box = this._$("#c-timers"); box.innerHTML = "";
    if (!(st.timers || []).length) box.innerHTML = `<small style="color:var(--secondary-text-color)">${t.cNoTimers}</small>`;
    for (const tm of st.timers || []) {
      const s = tm.left, h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
      const txt = (h ? `${h}:${String(m).padStart(2, "0")}` : `${m}`) + `:${String(sec).padStart(2, "0")}`;
      const row = document.createElement("div"); row.className = "row first";
      row.innerHTML = `<span><b style="font-weight:500;font-variant-numeric:tabular-nums">⏱ ${txt}${tm.active ? "" : " ⏸"}</b> <small></small></span><button class="plain" aria-label="${t.remove}">✕</button>`;
      row.querySelector("small").textContent = tm.name || "";
      row.querySelector("button").addEventListener("click", () => this._clockCall({ type: "hapocket/clock/action", action: "cancel_timer", timer_id: tm.id }, true));
      box.appendChild(row);
    }
    // Wecker nur neu zeichnen, wenn gerade nichts bearbeitet wird
    if (!this._alarmEditing) { this._alarms = (st.alarms || []).map((a) => ({ ...a })); this._clockRenderAlarms(); }
  }

  _clockRenderAlarms() {
    const t = this._t, box = this._$("#c-alarms");
    box.innerHTML = "";
    if (!(this._alarms || []).length) { box.innerHTML = `<small style="color:var(--secondary-text-color)">${t.cNone}</small>`; return; }
    this._alarms.forEach((a, idx) => {
      const el = document.createElement("div");
      el.style.cssText = "display:flex;flex-wrap:wrap;gap:8px 12px;align-items:center;padding:10px 0;border-top:1px solid var(--divider-color)";
      el.innerHTML = `<input type="time" class="c-time" style="font-size:20px;padding:4px 6px" value="${String(a.hour).padStart(2, "0")}:${String(a.minute).padStart(2, "0")}">
        <div class="choice c-days" style="gap:4px">${t.cDays.map((d, i) =>
          `<label style="padding:6px 9px"><input type="checkbox" value="${i}" ${(a.days >> i) & 1 ? "checked" : ""}><span>${d}</span></label>`).join("")}</div>
        <input type="text" class="c-lab" maxlength="40" placeholder="${t.cLabel}" style="flex:1 1 120px">
        <small class="c-once" style="color:var(--secondary-text-color)"></small>
        <label class="switch"><input type="checkbox" class="c-en" ${a.enabled ? "checked" : ""}><i></i></label>
        <button class="plain" aria-label="${t.remove}">✕</button>`;
      el.querySelector(".c-lab").value = a.label || "";
      el.querySelector(".c-once").textContent = a.days ? "" : t.cOnce;
      const save = (ms) => { this._alarmEditing = true; this._clockSaveAlarms(ms); };
      el.querySelector(".c-time").addEventListener("change", (e) => {
        const [h, m] = (e.target.value || "07:00").split(":").map((x) => parseInt(x, 10));
        a.hour = h || 0; a.minute = m || 0; a.enabled = true; el.querySelector(".c-en").checked = true; save(0);
      });
      el.querySelectorAll(".c-days input").forEach((c) => c.addEventListener("change", () => {
        a.days = [...el.querySelectorAll(".c-days input")].reduce((s, x) => s | (x.checked ? 1 << parseInt(x.value, 10) : 0), 0);
        el.querySelector(".c-once").textContent = a.days ? "" : t.cOnce; save(800);
      }));
      el.querySelector(".c-lab").addEventListener("input", (e) => { a.label = e.target.value; save(800); });
      el.querySelector(".c-en").addEventListener("change", (e) => { a.enabled = e.target.checked; save(0); });
      el.querySelector("button").addEventListener("click", () => { this._alarms.splice(idx, 1); this._clockRenderAlarms(); save(0); });
      box.appendChild(el);
    });
  }

  _clockSaveAlarms(ms) {
    clearTimeout(this._alarmTimer);
    this._alarmEditing = true;
    this._alarmTimer = setTimeout(async () => {
      await this._clockCall({ type: "hapocket/clock/set", alarms: (this._alarms || []).map((a) => ({
        id: a.id, hour: a.hour, minute: a.minute, days: a.days, label: a.label || "", enabled: !!a.enabled })) });
      this._alarmEditing = false;
    }, ms);
  }

  async _load() {
    try {
      const reg = await this._hass.callWS({ type: "config/entity_registry/list" });
      this._ids = {};
      for (const e of reg) if (e.platform === "hapocket") this._ids[e.unique_id.replace(/^hapocket_/, "")] = e.entity_id;
      const cfg = await this._hass.callWS({ type: "hapocket/standby/get" });
      this._items = (cfg.items || []).slice(0, 3);
      this._date = cfg.date !== false;
    } catch (err) { /* _sync zeigt den Zustand */ }
    const list = this._$("#all");
    const states = Object.values(this._hass.states).sort((a, b) => a.entity_id.localeCompare(b.entity_id));
    list.innerHTML = "";
    for (const s of states) {
      const o = document.createElement("option");
      o.value = s.entity_id;
      o.label = s.attributes.friendly_name || s.entity_id;
      list.appendChild(o);
    }
    this._all(".item").forEach((row, i) => {
      row.querySelector(".ent").value = this._items[i]?.entity || "";
      row.querySelector(".lab").value = this._items[i]?.label || "";
    });
    this._$("#date").checked = this._date;
    this._loaded = true;
    this._sync();
    if (this._tab === "zigbee") this._mqttCall({ type: "hapocket/mqtt/get" }, true);
    if (this._tab === "overview") this._wearCall({ type: "hapocket/wear/get" }, true);
    const sws = this._$("#switches");
    sws.innerHTML = "";
    for (const s of states) {
      if (!/^(switch|light|input_boolean)\./.test(s.entity_id) || this._ownIds().has(s.entity_id)) continue;
      const o = document.createElement("option");
      o.value = s.entity_id; o.label = s.attributes.friendly_name || s.entity_id;
      sws.appendChild(o);
    }
    if (this._tab === "battery") this._guardLoad();
    if (this._tab === "voice") this._wakeLoad();
  }

  _state(key) { const id = this._ids?.[key]; return id ? this._hass.states[id] : undefined; }
  _val(key) {
    const s = this._state(key);
    if (!s || s.state === "unknown" || s.state === "unavailable") return "–";
    try { if (this._hass.formatEntityState) return this._hass.formatEntityState(s); } catch (e) { /* unten weiter */ }
    return s.state + (s.attributes.unit_of_measurement ? " " + s.attributes.unit_of_measurement : "");
  }

  // Zeigt, was Home Assistant gerade weiß – aber nie in ein Feld hinein, in dem jemand tippt
  _sync() {
    if (!this._built || !this._loaded) return;
    const t = this._t;
    const active = this.shadowRoot.activeElement;
    const set = (sel, fn) => { const el = this._$(sel); if (el && el !== active) fn(el); };
    const on = (key) => this._state(key)?.state === "on";
    const alive = !!this._state("standby_auto") && this._state("standby_auto").state !== "unavailable";

    // Kopf
    const core = this._state("core_update"), app = this._state("app_update"), z2m = this._state("z2m_update");
    const updates = [core, app, z2m].filter((u) => u?.state === "on").length;
    const pill = this._$("#pill");
    const noStick = this._state("esp_connected")?.state === "off";   // „unbekannt“ (ESP am USB) zählt nicht
    pill.textContent = !alive ? t.off : noStick ? t.noStick : updates ? t.upd : t.ok;
    pill.className = "pill" + (!alive || noStick ? " bad" : updates ? " warn" : "");
    const ver = [core?.attributes?.installed_version && "Home Assistant " + core.attributes.installed_version,
      app?.attributes?.installed_version && "App " + app.attributes.installed_version].filter(Boolean).join("  ·  ");
    this._$("#sub").textContent = ver || t.sub;

    // Kacheln
    const charging = on("charging");
    this._$("#t-bat").textContent = this._val("battery_level");
    this._$("#t-bat-s").textContent = `${t.battery} · ${charging ? t.charging : t.discharging}`;
    this._$("#t-bat-ic").firstElementChild.setAttribute("icon", charging ? "mdi:battery-charging" : "mdi:battery");
    this._$("#t-temp").textContent = this._val("battery_temperature");
    this._$("#t-free").textContent = this._val("storage_free");
    this._$("#t-wr").textContent = this._val("written_today");
    const per = this._val("written_per_day");
    this._$("#t-wr-s").textContent = per === "–" ? t.written : `${t.written} · ${t.perDay} ${per}`;
    const stick = on("esp_connected");
    const stickText = stick ? t.connected : noStick ? t.disconnected : "–";
    this._$("#t-stick").textContent = stickText;
    this._$("#t-stick-ic").className = "ic " + (stick ? "good" : noStick ? "bad" : "");
    this._$("#z-state").innerHTML = "";
    this._$("#z-state").append(Object.assign(document.createElement("b"), { textContent: stickText, className: stick ? "good" : noStick ? "bad" : "" }));
    this._$("#t-scr").textContent = on("standby") ? t.standbyS : on("screen") ? t.on : t.offS;

    // Updates
    const upd = (u, txt, btn) => {
      const a = u?.attributes || {};
      const busy = a.in_progress === true || typeof a.in_progress === "number";
      const has = u?.state === "on";
      this._$(txt).textContent = !u ? "–" : has ? `${t.installed} ${a.installed_version} → ${a.latest_version}` : `${a.installed_version || "–"} · ${t.current}`;
      const b = this._$(btn);
      b.hidden = !has; b.disabled = busy; b.textContent = !busy ? t.install : a.update_percentage != null ? `${Math.round(a.update_percentage)} %` : t.running;
    };
    upd(core, "#u-core", "#u-core-b"); upd(app, "#u-app", "#u-app-b");
    this._$("#u-z2m-row").hidden = !z2m;
    if (z2m) {
      upd(z2m, "#u-z2m", "#u-z2m-b");
      const note = z2m.attributes?.release_summary;
      if (note) this._$("#u-z2m").textContent += ` · ${note}`;
    }

    // Display
    set("#auto", (el) => (el.checked = on("standby_auto")));
    set("#keep", (el) => (el.checked = on("screen_keep_on")));
    set("#scr", (el) => (el.checked = on("screen")));
    set("#after", (el) => { const v = this._state("standby_after")?.state; if (v && !isNaN(v)) el.value = Math.round(v); });
    const style = this._state("standby_style")?.state;
    this._all("input[name=style]").forEach((r) => { if (r !== active) r.checked = r.value === style; });
    set("#bright", (el) => { const b = this._state("screen")?.attributes?.brightness; if (b) el.value = b; });
    this._preview();
  }

  _line(item) {
    const s = this._hass.states[item.entity];
    if (!s) return null;
    let v = s.state;
    if (v === "unknown" || v === "unavailable") v = "–";
    else if (v.includes(".") && !isNaN(v)) v = String(Math.round(parseFloat(v) * 10) / 10);
    const unit = s.attributes.unit_of_measurement;
    const text = v + (unit ? " " + unit : "");
    return item.label ? `${item.label}: ${text}` : text;
  }

  _readItems() {
    const t = this._t;
    const out = [];
    this._all(".item").forEach((row) => {
      const entity = row.querySelector(".ent").value.trim();
      const label = row.querySelector(".lab").value.trim();
      const note = row.querySelector("small");
      if (!entity) { note.textContent = ""; note.className = ""; return; }
      const line = this._line({ entity, label });
      if (line === null) { note.textContent = t.unknown; note.className = "bad"; return; }
      const name = this._hass.states[entity].attributes.friendly_name;
      note.textContent = "→ " + line + (name ? "   ·   " + name : ""); note.className = "";
      out.push({ entity, label });
    });
    return out;
  }

  _itemsChanged(delay = 0) {
    this._items = this._readItems();
    this._preview();
    clearTimeout(this._saveTimer);
    this._saveTimer = setTimeout(() => this._save(), delay);
  }

  async _save() {
    try {
      await this._hass.callWS({ type: "hapocket/standby/set", items: this._items, date: this._date });
      this._toast(this._t.saved);
    } catch (err) { this._toast(err?.message || this._t.failed); }
  }

  async _call(domain, service, key, data = {}, done) {
    const entity_id = this._ids?.[key];
    if (!entity_id) { this._toast(this._t.missing); return; }
    try { await this._hass.callService(domain, service, { entity_id, ...data }); this._toast(done || this._t.saved); }
    catch (err) { this._toast(err?.message || this._t.failed); }
  }

  // MQTT im Netzwerk: fragt/ändert über die Erweiterung und zeigt den neuen Stand
  async _mqttCall(msg, quiet = false) {
    const t = this._t;
    try {
      this._mqtt = await this._hass.callWS(msg);
      if (!quiet) this._toast(t.saved);
    } catch (err) {
      if (!quiet) this._toast(err?.message || t.failed);
      if (!this._mqtt) { // noch nie geladen: sagen, woran es liegt, statt leere Felder zu zeigen
        this._$("#m-body").hidden = true;
        const need = this._$("#m-need");
        need.textContent = err?.message || t.missing; need.hidden = false;
        return false;
      }
      this._renderMqtt();
      return false;
    }
    this._renderMqtt();
    return true;
  }

  // ---- Weckwort ---------------------------------------------------------------------------------
  async _wakeLoad() {
    await this._wakeCall(null, true);
    this._animLoad();
    this._aiLoad();
    clearInterval(this._wakeTimer);
    this._wakeTimer = setInterval(() => {
      if (this._tab !== "voice" || !this.isConnected) { clearInterval(this._wakeTimer); return; }
      this._wakeCall(null, true);
    }, 10000);
  }

  async _animLoad() {
    try { this._animCustom = (await this._hass.callWS({ type: "hapocket/animation/get" })).custom; } catch (e) { /* bleibt wie es ist */ }
    this._animRender();
  }

  _animRender() {
    const t = this._t, c = this._animCustom;
    const mb = (b) => (b / 1048576).toLocaleString(this._hass?.language || "en", { maximumFractionDigits: 1 }) + " MB";
    this._$("#a-file").textContent = c ? `${c.name} (${mb(c.size)})` : t.animNoFile;
    this._$("#a-remove").hidden = !c;
  }

  async _animUpload(file) {
    const t = this._t;
    if (file.size > 15 * 1024 * 1024) { this._toast(t.animTypes); return; }
    this._toast(t.animUploading);
    try {
      const body = new FormData();
      body.append("file", file, file.name);
      const resp = await this._hass.fetchWithAuth("/api/hapocket/animation", { method: "POST", body });
      const data = await resp.json().catch(() => ({}));
      if (!resp.ok) throw new Error(data.message || `HTTP ${resp.status}`);
      this._animCustom = data;
      this._animRender();
      await this._wakeCall({ anim: "custom" }, true);   // hochgeladen = gewollt: gleich auswählen
      this._toast(t.animUploaded);
    } catch (err) { this._toast(err?.message || t.failed); }
  }

  async _animRemove() {
    try {
      const resp = await this._hass.fetchWithAuth("/api/hapocket/animation", { method: "DELETE" });
      if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
      this._animCustom = null;
      this._animRender();
      if (this._wake?.anim === "custom") await this._wakeCall({ anim: "eclipse" }, true);
      this._toast(this._t.saved);
    } catch (err) { this._toast(err?.message || this._t.failed); }
  }

  async _ownWakeUpload(files) {
    const t = this._t;
    if (files.some((f) => f.size > 5 * 1024 * 1024)) { this._toast(t.failed); return; }
    this._toast(t.animUploading);
    try {
      const body = new FormData();
      for (const f of files) body.append("file", f, f.name);
      const resp = await this._hass.fetchWithAuth("/api/hapocket/wakeword", { method: "POST", body });
      const data = await resp.json().catch(() => ({}));
      if (!resp.ok) throw new Error(data.message || `HTTP ${resp.status}`);
      await this._wakeCall({ model: data.id }, true);   // hochgeladen = gewollt: gleich auswählen
      this._toast(t.ownWakeUploaded);
    } catch (err) { this._toast(err?.message || t.failed); }
  }

  async _ownWakeRemove(id) {
    try {
      const resp = await this._hass.fetchWithAuth(`/api/hapocket/wakeword?id=${encodeURIComponent(id)}`, { method: "DELETE" });
      if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
      // war es das gewählte, hört die App wieder auf „Hey Jarvis“ – neu setzen startet das Zuhören neu
      await this._wakeCall(this._wake?.model === id ? { model: "hey_jarvis" } : null, true);
      this._toast(this._t.saved);
    } catch (err) { this._toast(err?.message || this._t.failed); }
  }

  // ---- KI-Assistent -----------------------------------------------------------------------------
  async _aiLoad() {
    try { this._ai = (await this._hass.callWS({ type: "hapocket/ai/list" })).providers; } catch (e) { this._ai = []; }
    if (!this._aiInit) {   // beim ersten Mal den schon eingerichteten Anbieter vorwählen
      this._aiInit = true;
      if (this._ai.length) this._$("#ai-prov").value = this._ai[this._ai.length - 1].provider;
    }
    this._aiProvider(true);
    await this._aiEngines();
  }

  _aiProvider(keepModels = false) {
    const t = this._t, prov = this._$("#ai-prov").value, info = AI_PROVIDERS[prov];
    const have = (this._ai || []).find((p) => p.provider === prov);
    const key = this._$("#ai-key");
    key.placeholder = have ? t.aiKeyKeep : "";
    if (!keepModels) key.value = "";
    this._$("#ai-where").textContent = `${t.aiKeyWhere} ${info.key}`;
    this._$("#ai-nospeech").hidden = info.speech;
    if (!keepModels || this._aiModelsFor !== prov) {
      const sel = this._$("#ai-model");
      sel.innerHTML = "";
      if (have?.model) sel.append(Object.assign(document.createElement("option"), { value: have.model, textContent: `${have.model} (${t.aiCurrent})` }));
      sel.disabled = !have; this._$("#ai-setup").disabled = !have;
      this._aiModelsFor = null;
    }
  }

  async _aiModels() {
    const t = this._t, prov = this._$("#ai-prov").value;
    this._toast(t.aiLoading);
    try {
      const res = await this._hass.callWS({ type: "hapocket/ai/models", provider: prov, api_key: this._$("#ai-key").value.trim() });
      const sel = this._$("#ai-model");
      sel.innerHTML = "";
      for (const m of res.models) {
        const tags = [m.id === res.recommended && t.aiRecommended, m.id === res.current && t.aiCurrent].filter(Boolean);
        sel.append(Object.assign(document.createElement("option"), { value: m.id, textContent: m.name + (tags.length ? ` (${tags.join(", ")})` : "") }));
      }
      sel.value = res.current || res.recommended || res.models[0].id;
      sel.disabled = false; this._$("#ai-setup").disabled = false;
      this._aiModelsFor = prov;
      this._toast(t.aiCount.replace("{n}", res.models.length));
    } catch (err) { this._toast(err?.message || t.failed); }
  }

  async _aiSetup() {
    const t = this._t, prov = this._$("#ai-prov").value, btn = this._$("#ai-setup");
    btn.disabled = true;
    this._toast(t.aiWorking);
    try {
      const res = await this._hass.callWS({
        type: "hapocket/ai/setup", provider: prov, model: this._$("#ai-model").value, api_key: this._$("#ai-key").value.trim(),
      });
      this._$("#ai-key").value = "";
      await this._aiLoad();
      // Hören/Sprechen: vom selben Anbieter, sonst das, was schon eingestellt ist, sonst das erste vorhandene
      await this._aiPipeline({ conversation: res.conversation, stt: res.stt, tts: res.tts });
      this._toast(t.aiDone);
    } catch (err) { this._toast(err?.message || t.failed); }
    btn.disabled = false;
  }

  _aiLang() {
    const lang = this._hass?.language || "en", country = this._hass?.config?.country;
    return { lang, pick: (list) => {
      const l = list || [];
      return l.find((x) => x.toLowerCase() === `${lang}-${country}`.toLowerCase()) || l.find((x) => x === lang)
        || l.find((x) => x.toLowerCase().startsWith(lang.toLowerCase())) || l[0] || null;
    } };
  }

  // Auswahl-Listen füllen: alle Assistenten / Spracherkennungen / Sprachausgaben, die Home Assistant kennt
  async _aiEngines() {
    const t = this._t, hass = this._hass, { lang } = this._aiLang();
    try {
      const [conv, stt, tts, pipes] = await Promise.all([
        hass.callWS({ type: "conversation/agent/list", language: lang }),
        hass.callWS({ type: "stt/engine/list", language: lang, country: hass.config?.country }),
        hass.callWS({ type: "tts/engine/list", language: lang, country: hass.config?.country }),
        hass.callWS({ type: "assist_pipeline/pipeline/list" }),
      ]);
      this._aiEng = {
        conv: conv.agents.filter((a) => a.supported_languages === "*" || a.supported_languages?.length),
        stt: stt.providers.filter((p) => p.supported_languages?.length),
        tts: tts.providers.filter((p) => p.supported_languages?.length),
      };
      this._aiPipe = pipes.pipelines.find((p) => p.name === PIPELINE_NAME) || null;
    } catch (err) { this._$("#ai-pipe-state").textContent = err?.message || t.failed; return; }
    const name = (id) => hass.states?.[id]?.attributes?.friendly_name || id;
    const fill = (sel, items, current) => {
      sel.innerHTML = "";
      sel.append(Object.assign(document.createElement("option"), { value: "", textContent: t.aiNone }));
      for (const it of items) sel.append(Object.assign(document.createElement("option"), { value: it.id, textContent: it.label }));
      sel.value = current && items.some((i) => i.id === current) ? current : "";
    };
    const p = this._aiPipe;
    fill(this._$("#ai-conv"), this._aiEng.conv.map((a) => ({ id: a.id, label: a.name || name(a.id) })), p?.conversation_engine);
    fill(this._$("#ai-stt"), this._aiEng.stt.map((e) => ({ id: e.engine_id, label: name(e.engine_id) })), p?.stt_engine);
    fill(this._$("#ai-tts"), this._aiEng.tts.map((e) => ({ id: e.engine_id, label: name(e.engine_id) })), p?.tts_engine);
    this._$("#ai-pipe-state").textContent = p ? "" : t.aiNoPipe;
    this._$("#ai-need-stt").hidden = this._aiEng.stt.length > 0;
  }

  // Assistent „HA-Pocket“ anlegen oder ändern und am Gerät auswählen. want: {conversation, stt, tts} überschreibt die Listen.
  async _aiPipeline(want) {
    const t = this._t, hass = this._hass, { lang, pick } = this._aiLang();
    if (!this._aiEng) await this._aiEngines();
    const eng = this._aiEng || { conv: [], stt: [], tts: [] }, p = this._aiPipe;
    const choose = (wanted, selId, list, field) => {
      const ok = (id) => id && list.some((e) => (e.engine_id || e.id) === id);
      if (ok(wanted)) return wanted;
      const sel = this._$(selId).value;
      if (ok(sel)) return sel;
      if (ok(p?.[field])) return p[field];
      return (list[0]?.engine_id || list[0]?.id) || null;
    };
    const conversation = choose(want.conversation, "#ai-conv", eng.conv, "conversation_engine") || "conversation.home_assistant";
    const stt = choose(want.stt, "#ai-stt", eng.stt, "stt_engine");
    const tts = choose(want.tts, "#ai-tts", eng.tts, "tts_engine");
    const sttLang = stt ? pick(eng.stt.find((e) => e.engine_id === stt)?.supported_languages) : null;
    const ttsLang = tts ? pick(eng.tts.find((e) => e.engine_id === tts)?.supported_languages) : null;
    const data = {
      name: PIPELINE_NAME, language: lang,
      conversation_engine: conversation, conversation_language: lang,
      stt_engine: stt, stt_language: sttLang,
      tts_engine: tts, tts_language: ttsLang, tts_voice: tts && tts === p?.tts_engine ? p.tts_voice ?? null : null,
      wake_word_entity: null, wake_word_id: null, prefer_local_intents: true,
    };
    try {
      if (p) await hass.callWS({ type: "assist_pipeline/pipeline/update", pipeline_id: p.id, ...data });
      else await hass.callWS({ type: "assist_pipeline/pipeline/create", ...data });
      await this._aiEngines();
      // am Gerät diesen Assistenten nehmen (Auswahl der Erweiterung)
      const id = this._voiceEntity("pipeline");
      if (id && hass.states[id]?.state !== PIPELINE_NAME) {
        for (let i = 0; i < 10 && !(this._hass.states[id]?.attributes?.options || []).includes(PIPELINE_NAME); i++) await new Promise((r) => setTimeout(r, 300));
        await this._hass.callService("select", "select_option", { entity_id: id, option: PIPELINE_NAME });
      }
      if (!want.conversation) this._toast(t.saved);
    } catch (err) { this._toast(err?.message || t.failed); }
  }

  async _animTest() {
    const t = this._t;
    try {
      const res = await this._hass.callWS({ type: "hapocket/wakeword/test" });
      this._toast(res.visible ? t.animShown : t.animHidden);
    } catch (err) { this._toast(err?.message || t.failed); }
  }

  // Die Auswahl-Einträge der Erweiterung (Assistent, Ende der Frage) über ihren Schlüssel finden
  _voiceEntity(key) {
    const all = this._hass?.entities || {};
    return Object.keys(all).find((id) => id.startsWith("select.") && all[id].platform === "hapocket" && all[id].translation_key === key);
  }

  async _voiceSelect(key, option) {
    const id = this._voiceEntity(key);
    if (!id) { this._toast(this._t.failed); return; }
    try { await this._hass.callService("select", "select_option", { entity_id: id, option }); this._toast(this._t.saved); }
    catch (err) { this._toast(err?.message || this._t.failed); }
  }

  _voiceRender() {
    const t = this._t, w = this._wake || {}, hass = this._hass;
    const active = this.shadowRoot.activeElement;
    const state = !w.voice_supported ? "old" : !w.voice || !w.enabled ? "off" : !w.voice_connected ? "wait" : (w.voice_state || "idle");
    this._$("#v-state").textContent = t.vs[state] || state;
    this._$("#v-state-ic").className = "ic " + (state === "old" ? "bad" : state === "off" || state === "wait" ? "" : "good");
    if (this._$("#v-on") !== active) this._$("#v-on").checked = !!w.voice;
    this._$("#v-on").disabled = !w.voice_supported;
    this._$("#v-need").hidden = !(w.voice && w.voice_supported && !w.enabled);
    this._$("#v-listen").disabled = !(w.voice && w.enabled && w.voice_connected);
    const vol = Number(w.voice_volume ?? -1), volKeys = [-1, 20, 40, 60, 80, 100];
    const near = vol < 0 ? -1 : volKeys.slice(1).reduce((a, b) => (Math.abs(b - vol) < Math.abs(a - vol) ? b : a));
    this._all("input[name=v-vol]").forEach((r) => { r.checked = Number(r.value) === near; r.disabled = !w.voice_supported; });
    const pipe = hass?.states?.[this._voiceEntity("pipeline")], sel = this._$("#v-pipe");
    const opts = pipe?.attributes?.options || [];
    if (sel.dataset.keys !== opts.join("|")) {
      sel.dataset.keys = opts.join("|");
      sel.innerHTML = "";
      for (const o of opts) sel.append(Object.assign(document.createElement("option"), { value: o, textContent: o === "preferred" ? t.voicePreferred : o }));
    }
    sel.disabled = !pipe;
    if (pipe && sel !== active) sel.value = pipe.state;
    const vad = hass?.states?.[this._voiceEntity("vad_sensitivity")];
    this._all("input[name=v-vad]").forEach((r) => { r.checked = r.value === vad?.state; r.disabled = !vad; });
  }

  // change = null: nur den Stand holen
  async _wakeCall(change, quiet = false) {
    const t = this._t;
    try {
      this._wake = await this._hass.callWS(change ? { type: "hapocket/wakeword/set", ...change } : { type: "hapocket/wakeword/get" });
      if (!quiet) this._toast(t.saved);
    } catch (err) {
      if (!quiet) this._toast(err?.message || t.failed);
      if (!this._wake) { const e = this._$("#w-err"); e.textContent = err?.message || t.missing; e.hidden = false; return; }
    }
    this._wakeRender();
  }

  _wakeRender() {
    const t = this._t, w = this._wake;
    if (!w) return;
    const active = this.shadowRoot.activeElement;
    const state = !w.enabled ? "off" : !w.mic ? "nomic" : w.error ? "error" : w.running ? "listening" : "starting";
    this._$("#w-state").textContent = t.ws[state];
    this._$("#w-state-ic").className = "ic " + (state === "listening" ? "good" : state === "off" || state === "starting" ? "" : "bad");
    const lang = this._hass?.language || "en";
    this._$("#w-last").textContent = w.last
      ? new Date(w.last * 1000).toLocaleString(lang, { weekday: "short", hour: "2-digit", minute: "2-digit" }) : t.never;
    this._$("#w-mic").hidden = !(w.enabled && !w.mic);
    const err = this._$("#w-err");
    err.hidden = !(w.enabled && w.mic && w.error); err.textContent = w.error || "";
    if (this._$("#w-on") !== active) this._$("#w-on").checked = !!w.enabled;
    this._$("#w-beep").checked = !!w.beep;
    this._$("#w-wake").checked = !!w.wake;
    const box = this._$("#w-models");
    const keys = Object.keys(w.models || {}).sort();
    if (box.dataset.keys !== keys.join(",")) {
      box.dataset.keys = keys.join(",");
      box.innerHTML = "";
      for (const k of keys) {
        const lab = document.createElement("label");
        const inp = Object.assign(document.createElement("input"), { type: "radio", name: "w-model", value: k });
        inp.addEventListener("change", () => this._wakeCall({ model: k }));
        lab.append(inp, Object.assign(document.createElement("span"), { textContent: w.models[k] }));
        box.append(lab);
      }
    }
    box.querySelectorAll("input").forEach((r) => (r.checked = r.value === w.model));
    const own = this._$("#w-own"), ownKeys = (w.custom || []).join(",");
    if (own.dataset.keys !== ownKeys + "|" + keys.map((k) => w.models[k]).join(",")) {
      own.dataset.keys = ownKeys + "|" + keys.map((k) => w.models[k]).join(",");
      own.innerHTML = "";
      if (!(w.custom || []).length) own.append(Object.assign(document.createElement("small"), { textContent: t.ownWakeNone }));
      for (const id of w.custom || []) {
        const line = Object.assign(document.createElement("span"), { style: "display:flex;gap:8px;align-items:center" });
        const del = Object.assign(document.createElement("button"), { className: "plain", textContent: t.animRemove });
        del.addEventListener("click", () => this._ownWakeRemove(id));
        line.append(Object.assign(document.createElement("small"), { textContent: `${w.models?.[id] || id} (${id})` }), del);
        own.append(line);
      }
    }
    this._all("input[name=w-anim]").forEach((r) => (r.checked = r.value === (w.anim || "eclipse")));
    this._voiceRender();
    const cut = Number(w.cutoff) || 0;
    this._all("input[name=w-sens]").forEach((r) => (r.checked = Math.abs(parseFloat(r.value) - cut) < 0.005));
  }

  // ---- Akkuschutz -------------------------------------------------------------------------------
  _ownIds() { return new Set(Object.values(this._ids || {})); }

  async _guardLoad() {
    try { this._guard = await this._hass.callWS({ type: "hapocket/battery/get" }); this._guardFill(true); }
    catch (err) { this._$("#g-phase").textContent = err?.message || this._t.missing; }
    clearInterval(this._guardTimer);
    this._guardTimer = setInterval(async () => {
      if (this._tab !== "battery" || !this.isConnected) { clearInterval(this._guardTimer); return; }
      try { this._guard = await this._hass.callWS({ type: "hapocket/battery/get" }); this._guardFill(false); } catch (e) { /* nächstes Mal */ }
    }, 15000);
  }

  _guardName() {
    const id = this._$("#g-entity").value.trim();
    const s = id && this._hass.states[id];
    const note = this._$("#g-name");
    note.textContent = !id ? "" : s ? (s.attributes.friendly_name || id) : this._t.unknown;
    note.className = id && !s ? "bad" : "";
  }

  // fields = true: auch die Eingabefelder füllen (nur beim Laden und nach dem Speichern)
  _guardFill(fields) {
    const t = this._t, g = this._guard;
    if (!g) return;
    if (fields) {
      this._$("#g-on").checked = !!g.enabled;
      this._$("#g-entity").value = g.entity || "";
      this._$("#g-low").value = g.low; this._$("#g-high").value = g.high;
      this._guardName();
    }
    this._$("#g-level").textContent = g.level == null ? "–" : `${g.level} %`;
    this._$("#g-level-s").textContent = `${t.guardNow} · ${g.charging ? t.charging : t.discharging}`;
    this._$("#g-level-ic").firstElementChild.setAttribute("icon", g.charging ? "mdi:battery-charging" : "mdi:battery");
    const sw = g.switch_state;
    this._$("#g-sw").textContent = !g.entity ? "–" : sw === "on" ? t.on : sw === "off" ? t.offS : "?";
    this._$("#g-sw-ic").className = "ic " + (sw === "on" ? "good" : "");
    this._$("#g-phase").textContent = t.phase[g.phase] || "";
    const p = this._$("#g-problem");
    p.hidden = !g.problem; p.textContent = g.problem ? t.problem[g.problem] || g.problem : "";
  }

  async _guardSave() {
    const t = this._t;
    const msg = {
      type: "hapocket/battery/set",
      enabled: this._$("#g-on").checked,
      entity: this._$("#g-entity").value.trim(),
      low: parseInt(this._$("#g-low").value, 10) || 30,
      high: parseInt(this._$("#g-high").value, 10) || 80,
    };
    try { this._guard = await this._hass.callWS(msg); this._guardFill(true); this._toast(t.saved); }
    catch (err) { this._toast(err?.message || t.failed); if (this._guard) this._$("#g-on").checked = !!this._guard.enabled; }
  }

  _renderMqtt() {
    const t = this._t, m = this._mqtt;
    if (!m) return;
    this._$("#m-need").textContent = t.mqttNeed;
    this._$("#m-need").hidden = m.available;
    this._$("#m-body").hidden = !m.available;
    this._$("#m-lan").checked = m.lan;
    this._$("#m-addr-row").hidden = !m.lan;
    const addr = this._$("#m-addr");
    addr.innerHTML = "";
    if (!m.addresses.length) addr.textContent = t.noWifi;
    for (const a of m.addresses) { addr.append(Object.assign(document.createElement("code"), { textContent: a }), " " + t.port + " "); }
    const box = this._$("#m-users");
    box.innerHTML = "";
    if (!m.users.length) box.append(Object.assign(document.createElement("span"), { textContent: t.noUsers, className: "hint", style: "color:var(--secondary-text-color)" }));
    for (const u of m.users) {
      const chip = Object.assign(document.createElement("span"), { className: "chip" });
      const del = Object.assign(document.createElement("button"), { className: "plain", textContent: "✕", title: `${t.remove}: ${u}` });
      del.setAttribute("aria-label", `${t.remove}: ${u}`);
      del.addEventListener("click", () => this._mqttCall({ type: "hapocket/mqtt/user", name: u, delete: true }));
      chip.append(u, del);
      box.append(chip);
    }
  }

  // --- ESPHome Builder ------------------------------------------------------------------------------
  _onDevice() { return ["127.0.0.1", "localhost"].includes(window.location.hostname); }

  // --- Matter ----------------------------------------------------------------------------------------
  async _matCall(msg, quiet = false) {
    try {
      this._mat = await this._hass.callWS(msg);
      if (!quiet) this._toast(this._t.saved);
    } catch (err) {
      if (!quiet) this._toast(err?.message || this._t.failed);
      if (!this._mat) this._$("#mt-detail").textContent = err?.message || this._t.missing;
    }
    this._matRender();
  }
  async _matConnect() {
    this._matBusy = true; this._matRender();
    try { this._mat = await this._hass.callWS({ type: "hapocket/matter/connect" }); }
    catch (err) { this._toast(err?.message || this._t.failed); }
    this._matBusy = false; this._matRender();
  }
  _matRender() {
    const t = this._t, m = this._mat;
    if (!m) return;
    const on = this._$("#mt-on");
    if (this.shadowRoot.activeElement !== on) on.checked = !!m.enabled;
    const st = m.state || "off", state = this._$("#mt-state");
    state.textContent = t.espStates[st] || st;
    state.className = st === "error" ? "bad" : "";
    this._$("#mt-detail").textContent = st === "running" ? `Matter Server ${m.version}` : (m.detail || "");
    this._$("#mt-ip6").hidden = !m.enabled || m.ipv6 !== false;
    const ram = this._$("#mt-ram");
    ram.hidden = !(m.ram_mb > 0 && m.ram_mb < 3400);
    if (!ram.hidden) ram.textContent = t.matRam(m.ram_mb);
    this._$("#mt-ha").textContent = t.matHaStates[m.ha === "ours" && !m.ha_loaded ? "wait" : m.ha] || "";
    const btn = this._$("#mt-connect");
    btn.hidden = m.ha !== "none";
    btn.disabled = st !== "running" || !!this._matBusy;
    btn.textContent = this._matBusy ? t.matConnecting : t.matConnect;
  }

  async _espCall(msg, quiet = false) {
    try {
      this._esp = await this._hass.callWS(msg);
      if (!quiet) this._toast(this._t.saved);
    } catch (err) {
      if (!quiet) this._toast(err?.message || this._t.failed);
      if (!this._esp) this._$("#e-detail").textContent = err?.message || this._t.missing;
    }
    this._espRender();
  }

  _espRender() {
    const t = this._t, e = this._esp;
    if (!e) return;
    const on = this._$("#e-on");
    if (this.shadowRoot.activeElement !== on) on.checked = !!e.enabled;
    const st = e.state || "off";
    this._$("#e-state").textContent = t.espStates[st] || st;
    this._$("#e-state").className = st === "error" ? "bad" : "";
    this._$("#e-detail").textContent = st === "running" ? (e.version ? `ESPHome ${e.version}` : "") : (e.detail || "");
    const ram = this._$("#e-ram");
    ram.hidden = !(e.ram_mb > 0 && e.ram_mb < 2800);
    if (!ram.hidden) ram.textContent = t.espRam(e.ram_mb);
    const open = this._$("#e-open");
    open.disabled = st !== "running";
    this._$("#e-open-hint").textContent = this._onDevice() ? "" : t.espOpenHint;
    const list = this._$("#e-builds");
    const builds = e.builds || [];
    const key = JSON.stringify(builds);
    if (list.dataset.key === key) return;   // nicht bei jedem Abruf neu zeichnen
    list.dataset.key = key;
    if (!builds.length) { list.innerHTML = `<p class="hint">${t.espNoBuilds}</p>`; return; }
    const lang = this._hass?.language || "en";
    list.innerHTML = builds.map((b, i) => `<div class="row${i ? "" : " first"}"><span>${this._esc(b.name)}
        <small>${new Date(b.time * 1000).toLocaleString(lang)} · ${Math.round(b.size / 1024)} kB</small></span>
        <button class="act ghost" data-flash="${i}">${t.espFlash}</button></div>`).join("");
    list.querySelectorAll("button[data-flash]").forEach((btn) => btn.addEventListener("click", async () => {
      const name = builds[Number(btn.dataset.flash)].name;
      if (!window.confirm(t.espFlashAsk(name))) return;
      try { await this._hass.callWS({ type: "hapocket/esphome/flash", name }); this._toast(t.espFlashing); }
      catch (err) { this._toast(err?.message || t.failed); }
    }));
  }

  // --- Speicher schonen -----------------------------------------------------------------------------------
  async _wearCall(msg, quiet = false) {
    try { this._wear = await this._hass.callWS(msg); if (!quiet) this._toast(this._t.saved); }
    catch (err) { if (!quiet) this._toast(err?.message || this._t.failed); }
    const t = this._t, w = this._wear;
    if (!w) return;
    this._all('input[name="wrc"]').forEach((r) => { r.checked = Number(r.value) === w.commit; });
    this._$("#wr-state").textContent = t.wearStates[w.commit_state] || w.commit_state || "";
    this._$("#wr-quiet").checked = !!w.quiet;
    this._$("#wr-hidden").textContent = w.quiet ? t.wearHidden(w.hidden || 0) : "";
  }

  // --- Backup --------------------------------------------------------------------------------------------
  async _bakCall(quiet = true) {
    try { this._bak = await this._hass.callWS({ type: "hapocket/backup/get" }); }
    catch (err) { if (!quiet) this._toast(err?.message || this._t.failed); }
    this._bakRender();
  }

  async _bakNow() {
    const b = this._$("#b-now");
    b.disabled = true; b.textContent = this._t.bakRunning;
    try { this._bak = await this._hass.callWS({ type: "hapocket/backup/now" }); this._toast(this._t.bakDone); }
    catch (err) { this._toast(err?.message || this._t.failed); }
    b.disabled = false; b.textContent = this._t.bakNow;
    this._bakRender();
  }

  _bakRender() {
    const t = this._t, b = this._bak;
    if (!b || !b.available) return;
    const fmt = (iso) => { try { return new Date(iso).toLocaleString(this._hass?.language || undefined, { dateStyle: "medium", timeStyle: "short" }); } catch (e) { return iso; } };
    this._$("#b-last").textContent = b.last_backup ? fmt(b.last_backup) : t.bakNever;
    this._$("#b-where").textContent = (b.agents || []).length ? b.agents.map((a) => a.name).join(", ") : t.bakLocal;
    this._$("#b-auto").textContent = t.bakSched[b.schedule] || b.schedule || "–";
    this._$("#b-warn").hidden = !!b.offsite;
    this._$("#b-ok").hidden = !b.offsite;
    if (b.running) { this._$("#b-now").disabled = true; this._$("#b-now").textContent = t.bakRunning; }
    const sd = b.sd || {}, app = sd.app || {}, found = !!app.found, ha = sd.ha || "missing";
    this._$("#b-sd-app").textContent = sd.app ? (found ? t.yes : t.no) : "–";
    this._$("#b-sd-ha").textContent = ha === "ok" ? t.yes : t.no;
    this._$("#b-sd-agent").textContent = sd.agent ? t.yes : t.no;
    let m;
    if (ha === "ok" && sd.agent) m = t.bakSdOk;
    else if (ha.startsWith("readonly")) m = `${t.bakSdRo} ${ha.slice(10)}`;
    else if (sd.app && !found) m = t.bakSdNoCard;
    else if (found) m = t.bakSdRestart;
    else m = "";
    this._$("#b-sd-msg").textContent = m;
  }

  _go(path) {
    history.pushState(null, "", path);
    window.dispatchEvent(new CustomEvent("location-changed", { detail: { replace: false } }));
  }

  // --- Fernzugriff ---------------------------------------------------------------------------------------
  async _remCall(msg, quiet = false, okText = null) {
    let ok = true;
    try {
      this._rem = await this._hass.callWS(msg);
      if (!quiet) this._toast(okText || this._t.saved);
    } catch (err) {
      ok = false;
      if (!quiet) this._toast(err?.message || this._t.failed);
      if (!this._rem) this._$("#r-detail").textContent = err?.message || this._t.missing;
    }
    this._remRender();
    return ok;
  }

  _remRender() {
    const t = this._t, r = this._rem;
    if (!r) return;
    const on = this._$("#r-on");
    if (this.shadowRoot.activeElement !== on) on.checked = !!r.enabled;
    const st = r.state || "off";
    this._$("#r-state").textContent = t.remStates[st] || st;
    this._$("#r-state").className = st === "error" ? "bad" : "";
    this._$("#r-detail").textContent = st === "running"
      ? [r.dns_name || r.tailnet, r.version ? `Tailscale ${r.version}` : ""].filter(Boolean).join(" · ")
      : (r.detail || "");
    const running = st === "running" && r.url;
    this._$("#r-addr-row").hidden = !running;
    this._$("#r-addr").textContent = r.url || "";
    this._$("#r-safe").hidden = !running;
    this._$("#r-login-box").hidden = !(r.enabled && (st === "needs_login" || r.logging_in || r.login_error));
    this._$("#r-login").disabled = !!r.logging_in || !(st === "needs_login" || st === "running");
    const link = this._$("#r-link");
    this._$("#r-link-row").hidden = !(r.auth_url || r.logging_in);
    link.hidden = !r.auth_url;
    if (r.auth_url) link.href = r.auth_url;
    this._$("#r-link-text").textContent = r.auth_url ? r.auth_url : (r.logging_in ? t.remLinkWait : "");
    const err = this._$("#r-err");
    err.hidden = !r.login_error; err.textContent = r.login_error || "";
    this._$("#r-logout").disabled = !(r.enabled && st === "running");
    for (const [id, v] of [["#r-host", r.hostname], ["#r-server", r.server]]) {
      const el = this._$(id);
      if (this.shadowRoot.activeElement !== el && !el.dataset.touched) el.value = v || "";
    }
  }

  _esc(s) { return String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c])); }

  _toast(text) {
    const m = this._$("#msg");
    m.textContent = text; m.classList.add("on");
    clearTimeout(this._toastTimer);
    this._toastTimer = setTimeout(() => m.classList.remove("on"), 2200);
  }

  _preview() {
    if (!this._built) return;
    const checked = this.shadowRoot.querySelector("input[name=style]:checked");
    const clock = (checked ? checked.value : this._state("standby_style")?.state) !== "black";
    const now = new Date();
    const lang = this._hass?.language || "en";
    this._$("#pt").textContent = clock ? now.toLocaleTimeString(lang, { hour: "2-digit", minute: "2-digit", hour12: false }) : "";
    this._$("#pd").textContent = clock && this._date ? now.toLocaleDateString(lang, { weekday: "long", day: "numeric", month: "long" }) : "";
    if (this._loaded) this._readItems();
    this._$("#pl").textContent = clock ? this._items.map((i) => this._line(i)).filter(Boolean).join("\n") : "";
  }
}

customElements.define("hapocket-panel", HaPocketPanel);

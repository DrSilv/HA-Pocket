// HA-Pocket: eigene Seite in der Seitenleiste von Home Assistant.
// Einstellungen für den Panel-Betrieb: Standby (schwarz / gedimmte Uhr), welche Infos unter der Uhr
// stehen, Helligkeit. Bewusst ohne Bausteine aus dem HA-Frontend, die erst nachgeladen werden müssten –
// so läuft die Seite mit jeder HA-Version.

const TEXT = {
  de: {
    title: "HA-Pocket",
    preview: "Vorschau",
    previewHint: "So sieht der Standby aus (in echt deutlich dunkler). Antippen weckt den Bildschirm.",
    standby: "Standby",
    standbyHint: "Wirkt im Panel-Modus der App (Knopf „Panel“). Der Bildschirm wird schwarz und ganz dunkel, bleibt aber wach für Berührungen.",
    auto: "Automatisch in den Standby",
    after: "nach Minuten ohne Berührung",
    style: "Anzeige im Standby",
    black: "Nur schwarz",
    clock: "Gedimmte Uhr",
    date: "Datum unter der Uhr",
    now: "Jetzt in den Standby",
    infos: "Infos unter der Uhr",
    infosHint: "Bis zu drei Einträge. Die Beschriftung ist frei wählbar – ohne Beschriftung steht nur der Wert da.",
    entity: "Eintrag suchen (Name oder ID)",
    label: "Beschriftung",
    none: "leer",
    remove: "Entfernen",
    unknown: "Diesen Eintrag gibt es nicht",
    screen: "Bildschirm",
    brightness: "Helligkeit im Betrieb",
    keepOn: "Bildschirm bleibt an (ohne Standby)",
    saved: "Gespeichert",
    failed: "Speichern fehlgeschlagen",
    missing: "Die HA-Pocket-App antwortet nicht. Läuft Home Assistant in HA-Pocket?",
  },
  en: {
    title: "HA-Pocket",
    preview: "Preview",
    previewHint: "This is what standby looks like (much darker in reality). A tap wakes the screen.",
    standby: "Standby",
    standbyHint: "Works in the app's panel mode (button “Panel”). The screen turns black and very dim but stays awake for touch.",
    auto: "Go to standby automatically",
    after: "after minutes without touch",
    style: "Standby display",
    black: "Black only",
    clock: "Dimmed clock",
    date: "Date below the clock",
    now: "Standby now",
    infos: "Info below the clock",
    infosHint: "Up to three entities. The label is yours to choose – without a label only the value is shown.",
    entity: "Search entity (name or ID)",
    label: "Label",
    none: "empty",
    remove: "Remove",
    unknown: "This entity does not exist",
    screen: "Screen",
    brightness: "Brightness in use",
    keepOn: "Keep screen on (no standby)",
    saved: "Saved",
    failed: "Saving failed",
    missing: "The HA-Pocket app does not answer. Is Home Assistant running inside HA-Pocket?",
  },
};

const CSS = `
  :host { display:block; height:100%; overflow:auto; background:var(--primary-background-color); color:var(--primary-text-color);
          font-family:var(--paper-font-body1_-_font-family, Roboto, sans-serif); }
  header { display:flex; align-items:center; gap:8px; height:56px; padding:0 12px; position:sticky; top:0; z-index:2;
           background:var(--app-header-background-color, var(--primary-color)); color:var(--app-header-text-color, #fff); font-size:20px; }
  main { max-width:860px; margin:0 auto; padding:16px; display:grid; gap:16px; }
  section { background:var(--card-background-color); border:1px solid var(--divider-color); border-radius:var(--ha-card-border-radius, 12px); padding:16px 18px; }
  h2 { margin:0 0 4px; font-size:18px; font-weight:500; }
  p.hint { margin:0 0 14px; color:var(--secondary-text-color); font-size:14px; line-height:1.4; }
  .row { display:flex; align-items:center; justify-content:space-between; gap:16px; padding:10px 0; border-top:1px solid var(--divider-color); flex-wrap:wrap; }
  .row:first-of-type { border-top:none; }
  .row > span { flex:1 1 200px; }
  input[type=number], input[type=text], input[type=search] { font:inherit; color:inherit; background:var(--secondary-background-color);
      border:1px solid var(--divider-color); border-radius:8px; padding:9px 10px; min-width:0; }
  input[type=number] { width:84px; text-align:right; }
  input:focus { outline:2px solid var(--primary-color); outline-offset:0; }
  input[type=range] { flex:1 1 220px; accent-color:var(--primary-color); }
  .switch { position:relative; width:44px; height:24px; flex:none; }
  .switch input { opacity:0; width:100%; height:100%; margin:0; cursor:pointer; position:absolute; z-index:1; }
  .switch i { position:absolute; inset:0; border-radius:12px; background:var(--disabled-text-color, #9e9e9e); transition:background .15s; }
  .switch i::after { content:""; position:absolute; top:3px; left:3px; width:18px; height:18px; border-radius:50%; background:#fff; transition:transform .15s; }
  .switch input:checked + i { background:var(--primary-color); }
  .switch input:checked + i::after { transform:translateX(20px); }
  .switch input:focus-visible + i { outline:2px solid var(--primary-color); outline-offset:2px; }
  .choice { display:flex; gap:8px; flex-wrap:wrap; }
  .choice label { border:1px solid var(--divider-color); border-radius:18px; padding:7px 14px; cursor:pointer; user-select:none; }
  .choice input { position:absolute; opacity:0; pointer-events:none; }
  .choice input:checked + span { color:var(--primary-color); font-weight:500; }
  .choice label:has(input:checked) { border-color:var(--primary-color); }
  button { font:inherit; border:none; border-radius:18px; padding:8px 16px; cursor:pointer; background:var(--primary-color); color:var(--text-primary-color, #fff); }
  button.plain { background:none; color:var(--secondary-text-color); padding:8px; }
  .item { display:grid; grid-template-columns:minmax(0,1.6fr) minmax(0,1fr) auto; gap:8px; align-items:center; padding:10px 0; border-top:1px solid var(--divider-color); }
  .item:first-of-type { border-top:none; }
  .item small { grid-column:1 / -1; color:var(--secondary-text-color); min-height:1.2em; }
  .item small.bad { color:var(--error-color); }
  @media (max-width:560px) { .item { grid-template-columns:minmax(0,1fr) auto; } .item input.lab { grid-column:1 / -1; grid-row:2; } }
  .screen { background:#000; border-radius:10px; aspect-ratio:16 / 9; max-width:560px; margin:0 auto; display:flex; flex-direction:column; align-items:center; justify-content:center;
            color:#8a8a8a; overflow:hidden; text-align:center; padding:12px; container-type:size; }
  .screen .t { font-size:22cqh; font-weight:200; line-height:1.1; color:#9a9a9a; }
  .screen .d { font-size:4.6cqh; color:#858585; }
  .screen .l { font-size:4.2cqh; color:#7a7a7a; margin-top:6cqh; line-height:1.5; white-space:pre-line; }
  #msg { position:fixed; left:50%; bottom:20px; transform:translateX(-50%); background:var(--primary-text-color); color:var(--primary-background-color);
         padding:8px 16px; border-radius:18px; opacity:0; transition:opacity .2s; pointer-events:none; font-size:14px; }
  #msg.on { opacity:.92; }
  .warn { color:var(--error-color); }
`;

class HaPocketPanel extends HTMLElement {
  constructor() {
    super();
    this.attachShadow({ mode: "open" });
    this._items = [];
    this._date = true;
    this._ids = null; // Schlüssel der Erweiterung → entity_id
    this._loaded = false;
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

  _build() {
    this._built = true;
    const t = this._t;
    const sw = (id) => `<label class="switch"><input type="checkbox" id="${id}"><i></i></label>`;
    this.shadowRoot.innerHTML = `<style>${CSS}</style>
      <header><span id="menu"></span><span>${t.title}</span></header>
      <main>
        <p class="warn" id="missing" hidden>${t.missing}</p>
        <section>
          <h2>${t.preview}</h2><p class="hint">${t.previewHint}</p>
          <div class="screen"><div class="t" id="pt"></div><div class="d" id="pd"></div><div class="l" id="pl"></div></div>
        </section>
        <section>
          <h2>${t.standby}</h2><p class="hint">${t.standbyHint}</p>
          <div class="row"><span>${t.auto}</span>${sw("auto")}</div>
          <div class="row"><label for="after"><span>… ${t.after}</span></label><input type="number" id="after" min="1" max="120" step="1" inputmode="numeric"></div>
          <div class="row"><span>${t.style}</span><div class="choice">
            <label><input type="radio" name="style" value="black"><span>${t.black}</span></label>
            <label><input type="radio" name="style" value="clock"><span>${t.clock}</span></label></div></div>
          <div class="row"><span>${t.date}</span>${sw("date")}</div>
          <div class="row"><span></span><button id="now">${t.now}</button></div>
        </section>
        <section>
          <h2>${t.infos}</h2><p class="hint">${t.infosHint}</p>
          <div id="items"></div>
          <datalist id="all"></datalist>
        </section>
        <section>
          <h2>${t.screen}</h2>
          <div class="row"><label for="bright"><span>${t.brightness}</span></label><input type="range" id="bright" min="1" max="255" step="1"></div>
          <div class="row"><span>${t.keepOn}</span>${sw("keep")}</div>
        </section>
      </main>
      <div id="msg" role="status"></div>`;

    // Menüknopf für die Seitenleiste (auf schmalen Bildschirmen); gehört zur Grundausstattung des Frontends
    this._menu = document.createElement("ha-menu-button");
    this._menu.hass = this._hass; this._menu.narrow = this._narrow;
    this._$("#menu").appendChild(this._menu);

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

    this._$("#auto").addEventListener("change", (e) => this._call("switch", e.target.checked ? "turn_on" : "turn_off", "standby_auto"));
    this._$("#keep").addEventListener("change", (e) => this._call("switch", e.target.checked ? "turn_on" : "turn_off", "screen_keep_on"));
    this._$("#after").addEventListener("change", (e) => {
      const v = Math.min(120, Math.max(1, parseInt(e.target.value, 10) || 1));
      e.target.value = v;
      this._call("number", "set_value", "standby_after", { value: v });
    });
    this.shadowRoot.querySelectorAll("input[name=style]").forEach((r) =>
      r.addEventListener("change", () => { this._call("select", "select_option", "standby_style", { option: r.value }); this._preview(); }));
    this._$("#date").addEventListener("change", (e) => { this._date = e.target.checked; this._save(); this._preview(); });
    this._$("#now").addEventListener("click", () => this._call("switch", "turn_on", "standby"));
    this._$("#bright").addEventListener("change", (e) => this._call("light", "turn_on", "screen", { brightness: parseInt(e.target.value, 10) }));
    this._clock = setInterval(() => this._preview(), 10000);
  }

  disconnectedCallback() { clearInterval(this._clock); }
  connectedCallback() { if (this._built) { clearInterval(this._clock); this._clock = setInterval(() => this._preview(), 10000); } }

  async _load() {
    try {
      const reg = await this._hass.callWS({ type: "config/entity_registry/list" });
      this._ids = {};
      for (const e of reg) if (e.platform === "hapocket") this._ids[e.unique_id.replace(/^hapocket_/, "")] = e.entity_id;
      const cfg = await this._hass.callWS({ type: "hapocket/standby/get" });
      this._items = (cfg.items || []).slice(0, 3);
      this._date = cfg.date !== false;
    } catch (err) {
      this._$("#missing").hidden = false;
    }
    const list = this._$("#all");
    const states = Object.values(this._hass.states).sort((a, b) => a.entity_id.localeCompare(b.entity_id));
    list.innerHTML = "";
    for (const s of states) {
      const o = document.createElement("option");
      o.value = s.entity_id;
      o.label = s.attributes.friendly_name || s.entity_id;
      list.appendChild(o);
    }
    this.shadowRoot.querySelectorAll(".item").forEach((row, i) => {
      row.querySelector(".ent").value = this._items[i]?.entity || "";
      row.querySelector(".lab").value = this._items[i]?.label || "";
    });
    this._$("#date").checked = this._date;
    this._loaded = true;
    this._sync();
  }

  _state(key) { const id = this._ids?.[key]; return id ? this._hass.states[id] : undefined; }

  // Zeigt, was Home Assistant gerade weiß – aber nie in ein Feld hinein, in dem jemand tippt
  _sync() {
    if (!this._built || !this._loaded) return;
    const active = this.shadowRoot.activeElement;
    const set = (sel, fn) => { const el = this._$(sel); if (el && el !== active) fn(el); };
    const on = (key) => this._state(key)?.state === "on";
    set("#auto", (el) => (el.checked = on("standby_auto")));
    set("#keep", (el) => (el.checked = on("screen_keep_on")));
    set("#after", (el) => { const v = this._state("standby_after")?.state; if (v && !isNaN(v)) el.value = Math.round(v); });
    const style = this._state("standby_style")?.state;
    this.shadowRoot.querySelectorAll("input[name=style]").forEach((r) => { if (r !== active) r.checked = r.value === style; });
    set("#bright", (el) => { const b = this._state("screen")?.attributes?.brightness; if (b) el.value = b; });
    this._$("#missing").hidden = !!this._state("standby_auto") && this._state("standby_auto").state !== "unavailable";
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
    this.shadowRoot.querySelectorAll(".item").forEach((row) => {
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
    } catch (err) { this._toast(this._t.failed); }
  }

  async _call(domain, service, key, data = {}) {
    const entity_id = this._ids?.[key];
    if (!entity_id) { this._toast(this._t.missing); return; }
    try { await this._hass.callService(domain, service, { entity_id, ...data }); this._toast(this._t.saved); }
    catch (err) { this._toast(err?.message || this._t.failed); }
  }

  _toast(text) {
    const m = this._$("#msg");
    m.textContent = text; m.classList.add("on");
    clearTimeout(this._toastTimer);
    this._toastTimer = setTimeout(() => m.classList.remove("on"), 1800);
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

(() => {
"use strict";
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
const root = document.documentElement;
const T = window.I18N;

/* ---------- kleine Töne (Web Audio, nur nach Klick) ---------- */
let ac;
function beep(f = 660, d = .08, type = "square", v = .05) {
  try {
    ac = ac || new (window.AudioContext || window.webkitAudioContext)();
    const o = ac.createOscillator(), g = ac.createGain();
    o.type = type; o.frequency.value = f; g.gain.value = v;
    g.gain.exponentialRampToValueAtTime(.0001, ac.currentTime + d);
    o.connect(g).connect(ac.destination); o.start(); o.stop(ac.currentTime + d);
  } catch (e) {}
}
const vib = p => { try { navigator.vibrate && navigator.vibrate(p); } catch (e) {} };

/* ---------- Nav + Fortschritt (Fallback) ---------- */
const nav = $("#nav"), prog = $(".progress");
const hasTimeline = CSS.supports("animation-timeline: scroll()");
addEventListener("scroll", () => {
  nav.classList.toggle("scrolled", scrollY > 20);
  if (!hasTimeline) prog.style.transform = `scaleX(${scrollY / (document.body.scrollHeight - innerHeight)})`;
}, { passive: true });

/* ---------- Standby-Design ---------- */
const themeBtn = $("#themeBtn");
const setIcon = () => themeBtn.textContent = root.classList.contains("standby") ? "☀️" : "🌙";
setIcon();
themeBtn.addEventListener("click", () => {
  const go = () => { root.classList.toggle("standby"); setIcon();
    try { localStorage.setItem("standby", root.classList.contains("standby") ? "1" : "0"); } catch (e) {} };
  document.startViewTransition && !reduce ? document.startViewTransition(go) : go();
  beep(root.classList.contains("standby") ? 880 : 440, .1, "sine");
});

/* ---------- Sprachwahl ---------- */
const langSel = $("#lang");
langSel && langSel.addEventListener("change", () => { try { localStorage.setItem("lang", langSel.value); } catch (e) {} location.href = langSel.selectedOptions[0].dataset.href; });

/* ---------- Laufband verdoppeln ---------- */
const track = $("#track"); track.innerHTML += track.innerHTML;

/* ---------- Einblenden beim Scrollen ---------- */
const io = new IntersectionObserver(es => es.forEach(e => {
  if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
}), { threshold: .15 });
$$(".reveal").forEach((el, i) => { el.style.transitionDelay = (i % 4) * 80 + "ms"; io.observe(el); });

/* ---------- Zigbee-Netz im Hintergrund (Canvas) ---------- */
const mesh = $("#mesh"), mx = mesh.getContext("2d");
let W, H, nodes = [], pulses = [], mouse = { x: -999, y: -999 };
function sizeMesh() {
  const dpr = Math.min(devicePixelRatio || 1, 2);
  W = mesh.clientWidth; H = mesh.clientHeight;
  mesh.width = W * dpr; mesh.height = H * dpr; mx.setTransform(dpr, 0, 0, dpr, 0, 0);
  const n = Math.round(W * H / 26000);
  nodes = Array.from({ length: n }, () => ({
    x: Math.random() * W, y: Math.random() * H,
    vx: (Math.random() - .5) * .3, vy: (Math.random() - .5) * .3,
    r: 3 + Math.random() * 4, c: Math.random() < .2 ? "#fbbf24" : Math.random() < .15 ? "#16a34a" : "#18bcf2"
  }));
}
sizeMesh(); addEventListener("resize", sizeMesh);
mesh.parentElement.addEventListener("pointermove", e => { const b = mesh.getBoundingClientRect(); mouse.x = e.clientX - b.left; mouse.y = e.clientY - b.top; });
mesh.parentElement.addEventListener("pointerleave", () => mouse.x = -999);
let meshVisible = true;
new IntersectionObserver(([e]) => meshVisible = e.isIntersecting).observe(mesh);
function drawMesh() {
  requestAnimationFrame(drawMesh);
  if (!meshVisible) return;
  mx.clearRect(0, 0, W, H);
  const dark = root.classList.contains("standby");
  const link = dark ? "229,231,235" : "31,41,55";
  for (const a of nodes) {
    if (!reduce) { a.x += a.vx; a.y += a.vy; }
    if (a.x < 0 || a.x > W) a.vx *= -1;
    if (a.y < 0 || a.y > H) a.vy *= -1;
    const dx = a.x - mouse.x, dy = a.y - mouse.y, d = Math.hypot(dx, dy);
    if (d < 120) { a.x += dx / d * 1.5; a.y += dy / d * 1.5; }
  }
  for (let i = 0; i < nodes.length; i++) for (let j = i + 1; j < nodes.length; j++) {
    const a = nodes[i], b = nodes[j], d = Math.hypot(a.x - b.x, a.y - b.y);
    if (d < 150) {
      mx.strokeStyle = `rgba(${link},${(1 - d / 150) * .18})`; mx.lineWidth = 2;
      mx.beginPath(); mx.moveTo(a.x, a.y); mx.lineTo(b.x, b.y); mx.stroke();
      if (!reduce && Math.random() < .0008) pulses.push({ a, b, t: 0 });
    }
  }
  pulses = pulses.filter(p => (p.t += .02) < 1);
  for (const p of pulses) {
    const x = p.a.x + (p.b.x - p.a.x) * p.t, y = p.a.y + (p.b.y - p.a.y) * p.t;
    mx.fillStyle = "#fbbf24"; mx.beginPath(); mx.arc(x, y, 4, 0, 7); mx.fill();
  }
  for (const a of nodes) {
    mx.globalAlpha = .55; mx.fillStyle = a.c; mx.strokeStyle = dark ? "#e5e7eb" : "#1f2937"; mx.lineWidth = 2;
    mx.beginPath(); mx.arc(a.x, a.y, a.r, 0, 7); mx.fill(); mx.stroke(); mx.globalAlpha = 1;
  }
}
drawMesh();

/* ---------- Maskottchen: Augen folgen, Antippen = schlafen ---------- */
const mascot = $("#mascot"), pupils = $("#pupils"), mouth = $("#mouth");
addEventListener("pointermove", e => {
  const b = mascot.getBoundingClientRect();
  const cx = b.left + b.width * .47, cy = b.top + b.height * .45;
  const a = Math.atan2(e.clientY - cy, e.clientX - cx), d = Math.min(1, Math.hypot(e.clientX - cx, e.clientY - cy) / 300);
  pupils.setAttribute("transform", `translate(${Math.cos(a) * 6 * d - 2} ${Math.sin(a) * 6 * d + 2})`);
}, { passive: true });
let sleeping = false;
mascot.addEventListener("click", () => {
  sleeping = !sleeping; mascot.classList.toggle("sleep", sleeping);
  $("#eyes").style.opacity = sleeping ? 0 : 1;
  mouth.setAttribute("d", sleeping ? "M85 96 Q105 104 125 96" : "M70 86 Q105 120 140 86 Z");
  mouth.setAttribute("fill", sleeping ? "none" : "#1f2937");
  mouth.setAttribute("stroke", "#18bcf2"); mouth.setAttribute("stroke-width", sleeping ? 5 : 0);
  beep(sleeping ? 300 : 900, .15, "sine"); vib(20);
});
mascot.style.cursor = "pointer";

/* ---------- Sticker ziehen (mit Schwung) ---------- */
$$(".drag").forEach(el => {
  let sx, sy, ox = 0, oy = 0, vx = 0, vy = 0, lx, ly, raf, rot = parseFloat((el.style.transform.match(/-?\d+/) || [0])[0]);
  const apply = () => el.style.translate = `${ox}px ${oy}px`;
  el.addEventListener("pointerdown", e => {
    cancelAnimationFrame(raf); el.setPointerCapture(e.pointerId);
    sx = e.clientX - ox; sy = e.clientY - oy; lx = e.clientX; ly = e.clientY;
    el.style.zIndex = 10; el.style.rotate = (rot * -1) + "deg"; beep(520, .05);
  });
  el.addEventListener("pointermove", e => {
    if (!el.hasPointerCapture(e.pointerId)) return;
    ox = e.clientX - sx; oy = e.clientY - sy; vx = e.clientX - lx; vy = e.clientY - ly; lx = e.clientX; ly = e.clientY; apply();
  });
  el.addEventListener("pointerup", () => {
    el.style.rotate = "";
    const glide = () => { vx *= .9; vy *= .9; ox += vx; oy += vy; apply(); if (Math.abs(vx) + Math.abs(vy) > .3) raf = requestAnimationFrame(glide); };
    if (!reduce) glide();
  });
});

/* ---------- ESP-Flash-Demo ---------- */
const flashBtn = $("#flashBtn"), log = $("#log"), fill = $("#meterFill"), meter = $("#meter"), phone = $("#phone"), esp = $("#espSvg"), steps = $$("#flashSteps li");
const lines = T.lines;
let state = "idle";
steps[0].classList.add("on");
flashBtn.addEventListener("click", () => {
  if (state === "idle") {
    state = "busy"; flashBtn.disabled = true; flashBtn.textContent = T.flashing;
    phone.classList.add("flashing"); steps[1].classList.add("on"); log.textContent = ""; vib(30);
    const DUR = reduce ? 600 : 4800, t0 = performance.now(); let li = 0;
    const tick = now => {
      const p = Math.min(1, (now - t0) / DUR);
      fill.style.width = (p * 100) + "%"; meter.setAttribute("aria-valuenow", Math.round(p * 100));
      while (li < lines.length && p >= li / (lines.length - 1)) { log.textContent += lines[li++] + "\n"; log.scrollTop = 1e6; beep(700 + li * 40, .03); }
      $("#led2").setAttribute("fill", Math.floor(now / 90) % 2 ? "#ef4444" : "#fff");
      if (p < 1) requestAnimationFrame(tick);
      else { phone.classList.remove("flashing"); state = "done"; flashBtn.disabled = false; flashBtn.textContent = T.unplug; $("#led2").setAttribute("fill", "#22c55e");
        beep(880, .12, "sine"); setTimeout(() => beep(1320, .2, "sine"), 120); vib([30, 50, 30]); }
    };
    requestAnimationFrame(tick);
  } else if (state === "done") {
    state = "bt"; esp.classList.add("unplug"); phone.classList.add("unplugged"); steps[2].classList.add("on");
    log.textContent += T.searching;
    setTimeout(() => { log.textContent += T.connected; log.scrollTop = 1e6; beep(1046, .25, "sine"); confetti(innerWidth * .7, innerHeight * .5, 90); }, 1400);
    flashBtn.textContent = T.again;
  } else if (state === "bt") {
    state = "idle"; esp.classList.remove("unplug"); phone.classList.remove("unplugged"); fill.style.width = 0;
    steps.forEach((s, i) => s.classList.toggle("on", i === 0)); $("#led2").setAttribute("fill", "#fff");
    log.textContent = T.ready; flashBtn.textContent = T.flash;
  }
});

/* ---------- Uhrzeiten ---------- */
const fmt = new Intl.DateTimeFormat(T.locale, { hour: "2-digit", minute: "2-digit" });
const clocks = () => { const t = fmt.format(new Date()); ["#phClock", "#tClock", "#sbClock"].forEach(s => $(s).textContent = t); };
clocks(); setInterval(clocks, 10000);

/* ---------- Mini-Wandpanel ---------- */
const house = buildHouse();
$$("[data-t]").forEach(t => {
  t.addEventListener("click", () => {
    t.classList.toggle("on"); beep(t.classList.contains("on") ? 880 : 520, .05); vib(10);
    house && house.set(t.dataset.room, t.classList.contains("on"));
  });
  house && house.set(t.dataset.room, t.classList.contains("on"));
});
const sb = $("#standby");
$("#sbTile").addEventListener("click", () => { sb.classList.add("on"); house && house.night(true); beep(300, .2, "sine"); });
sb.addEventListener("click", () => { sb.classList.remove("on"); house && house.night(false); beep(900, .08, "sine"); });

/* ---------- Mini-3D-Haus: reines CSS-3D, gesteuert von den Kacheln ---------- */
function buildHouse() {
  const wrap = $("#houseWrap"), host = $("#house");
  if (!wrap || !host) return null;
  const scene = document.createElement("div"); scene.className = "scene"; host.appendChild(scene);
  const el = (parent, cls, css) => { const d = document.createElement("div"); if (cls) d.className = cls; if (css) d.style.cssText = css; parent.appendChild(d); return d; };
  const group = (parent, cls, x = 0, y = 0, z = 0, extra = "") =>
    el(parent, "bx " + (cls || ""), `transform:translate3d(${x}px,${y}px,${z}px) ${extra}`);
  // Quader aus 5 Flächen (ohne Boden), Mittelpunkt bei x/y/z
  function box(parent, cls, w, h, d, x, y, z) {
    const g = group(parent, cls, x, y, z);
    const face = (fw, fh, tr, c) => el(g, "f " + c, `width:${fw}px;height:${fh}px;left:${-fw / 2}px;top:${-fh / 2}px;transform:${tr}`);
    face(w, h, `translateZ(${d / 2}px)`, "fr");
    face(w, h, `rotateY(180deg) translateZ(${d / 2}px)`, "bk");
    face(d, h, `rotateY(90deg) translateZ(${w / 2}px)`, "s");
    face(d, h, `rotateY(-90deg) translateZ(${w / 2}px)`, "s");
    face(w, d, `rotateX(90deg) translateZ(${h / 2}px)`, "t");
    return g;
  }
  // flache Fläche (liegend) auf Höhe y
  const flat = (parent, cls, w, d, x, y, z) => el(parent, cls, `width:${w}px;height:${d}px;left:${-w / 2}px;top:${-d / 2}px;transform:translate3d(${x}px,${y}px,${z}px) rotateX(90deg)`);
  const upright = (parent, cls, w, h, x, y, z, ry = 0) => el(parent, cls, `width:${w}px;height:${h}px;left:${-w / 2}px;top:${-h / 2}px;transform:translate3d(${x}px,${y}px,${z}px) rotateY(${ry}deg)`);

  box(scene, "grass", 360, 10, 270, 0, 5, 0);
  box(scene, "wall", 232, 6, 152, 0, -3, 0);
  // Wände: hinten, links, rechts, Trennwand, niedrige Brüstung vorne
  box(scene, "wall", 232, 110, 6, 0, -55, -73);
  box(scene, "wall", 6, 110, 152, -113, -55, 0);
  box(scene, "wall", 6, 110, 152, 113, -55, 0);
  box(scene, "wall", 6, 110, 140, 10, -55, -3);
  box(scene, "wall", 232, 16, 6, 0, -8, 73);

  const rooms = {};
  const room = (name, cx, w) => {
    const r = group(scene, "room " + name); rooms[name] = r;
    r.dataset.room = name;
    box(r, "floor", w - 4, 2, 140, cx, -7, -3);
    flat(r, "glow", w + 30, 150, cx, -9, -3);
    el(r, "cord", `height:28px;left:${cx - 1}px;top:-110px;transform:translateZ(-3px)`);
    el(r, "bulb", `left:${cx - 8}px;top:-84px;transform:translateZ(-3px)`);
    r.wins = [upright(r, "win", 38, 30, cx, -66, -69.5)];
    return r;
  };
  room("living", -51.5, 119);
  room("kitchen", 61.5, 99);
  // Fenster außen an den Seiten
  rooms.living.wins.push(upright(rooms.living, "win", 40, 30, -116.5, -66, -10, -90));
  rooms.kitchen.wins.push(upright(rooms.kitchen, "win", 40, 30, 116.5, -66, -10, 90));
  // Möbel
  box(rooms.living, "sofa", 64, 14, 26, -55, -15, -52);
  box(rooms.living, "sofa", 64, 26, 7, -55, -21, -66);
  box(rooms.living, "table", 34, 10, 22, -55, -11, 5);
  box(rooms.kitchen, "counter", 86, 30, 24, 61, -23, -58);
  box(rooms.kitchen, "table", 36, 22, 30, 55, -17, 22);
  // Kaffeemaschine mit Dampf und LED
  const coffee = group(scene, "coffee"); coffee.dataset.room = "coffee";
  box(coffee, "machine", 20, 26, 16, 40, -51, -58);
  el(coffee, "led", `left:${37}px;top:${-54}px;transform:translateZ(${-49.5}px)`);
  for (let i = 0; i < 3; i++) el(coffee, "steam", `left:${36}px;top:${-72}px;transform:translateZ(-58px)`);
  // ESP32-C6 im Garten mit Funkringen
  const zig = group(scene, "zig"); zig.dataset.room = "zigbee";
  box(zig, "esp", 22, 7, 14, -150, -3.5, 70);
  const rings = group(zig, "", -150, -1, 70, "rotateX(90deg)");
  for (let i = 0; i < 3; i++) el(rings, "ring");
  // schwebendes Dach (zwei Flächen)
  const roof = group(scene, "roof");
  const L = Math.hypot(45, 82), a = 90 - Math.atan2(45, 82) * 180 / Math.PI;
  el(roof, "roofp", `width:252px;height:${L}px;left:-126px;top:${-L / 2}px;transform:translate3d(0,-200px,41px) rotateX(${a}deg)`);
  el(roof, "roofp", `width:252px;height:${L}px;left:-126px;top:${-L / 2}px;transform:translate3d(0,-200px,-41px) rotateX(${-a}deg)`);

  // Drehen per Ziehen, sanftes Pendeln im Leerlauf
  let base = -32, drag = null, moved = 0, t0 = performance.now(), lastUser = 0;
  const fit = () => scene.style.setProperty("--hs", Math.min(1.15, wrap.clientWidth / (wrap.clientWidth < 500 ? 600 : 520)).toFixed(3));
  fit(); addEventListener("resize", fit);
  wrap.addEventListener("pointerdown", e => { drag = e.clientX; moved = 0; wrap.setPointerCapture(e.pointerId); });
  wrap.addEventListener("pointermove", e => { if (drag === null) return; const dx = e.clientX - drag; drag = e.clientX; moved += Math.abs(dx); base += dx * .5; lastUser = performance.now(); });
  wrap.addEventListener("pointerup", e => {
    if (drag !== null && moved < 6) {
      wrap.releasePointerCapture(e.pointerId);
      const hit = document.elementFromPoint(e.clientX, e.clientY);
      const r = hit && hit.closest("[data-room]");
      const tile = r && $(`.tile[data-room="${r.dataset.room}"]`);
      if (tile) tile.click();
    }
    drag = null;
  });
  let vis = true; new IntersectionObserver(([en]) => vis = en.isIntersecting).observe(wrap);
  (function spin(now) {
    requestAnimationFrame(spin);
    if (!vis) return;
    const sway = reduce || now - lastUser < 2500 ? 0 : Math.sin((now - t0) / 2400) * 9;
    scene.style.setProperty("--ry", (base + sway).toFixed(2) + "deg");
  })(t0);

  return {
    set(name, on) {
      if (name === "living" || name === "kitchen") { rooms[name].classList.toggle("on", on); rooms[name].wins.forEach(w => w.classList.toggle("lit", on)); }
      if (name === "coffee") coffee.classList.toggle("on", on);
      if (name === "zigbee") zig.classList.toggle("on", on);
    },
    night(on) { wrap.classList.toggle("night", on); }
  };
}
let batt = 62, charging = true;
setInterval(() => {
  batt += charging ? 1 : -1;
  if (batt >= 80) charging = false; if (batt <= 30) charging = true;
  $("#battTxt").textContent = batt; $("#battBar").style.width = batt + "%";
  $("#battState").textContent = charging ? T.charging : T.guard;
  $("#temp").textContent = (21 + Math.sin(Date.now() / 9000) * .6).toLocaleString(T.locale,{minimumFractionDigits:1,maximumFractionDigits:1}) + "°";
}, 900);

/* ---------- 3D-Kippen der Karten ---------- */
if (!reduce && matchMedia("(hover:hover)").matches) $$(".tilt").forEach(c => {
  c.addEventListener("pointermove", e => {
    const b = c.getBoundingClientRect(), x = (e.clientX - b.left) / b.width - .5, y = (e.clientY - b.top) / b.height - .5;
    c.style.transform = `perspective(800px) rotateY(${x * 14}deg) rotateX(${-y * 14}deg) translateZ(10px)`;
  });
  c.addEventListener("pointerleave", () => c.style.transform = "");
});

/* ---------- Bildergalerie ---------- */
const lb = $("#lightbox");
$$("#gallery img").forEach(img => img.addEventListener("click", () => { lb.querySelector("img").src = img.src; lb.querySelector("img").alt = img.alt; lb.showModal(); }));
lb.addEventListener("click", () => lb.close());

/* ---------- 64-Bit-Check ---------- */
$$(".abi button").forEach(b => b.addEventListener("click", () => {
  $$(".abi button").forEach(x => x.className = "");
  const ok = !!b.dataset.ok; b.className = ok ? "ok" : "no";
  $("#abiMsg").textContent = ok ? T.abiOk : T.abiNo;
  ok ? (beep(880, .1, "sine"), confetti(b.getBoundingClientRect().left, b.getBoundingClientRect().top, 40)) : beep(200, .2, "sawtooth", .03);
}));

/* ---------- „Start“ 3 Sekunden halten ---------- */
const hold = $("#holdBtn"), holdFill = hold.querySelector(".fill"), holdTxt = $("#holdTxt");
let ht, hStart;
const holdLoop = now => {
  const p = Math.min(1, (now - hStart) / 3000);
  holdFill.style.transform = `scaleX(${p})`;
  holdTxt.textContent = p < 1 ? T.holding.replace("{s}", (3 - p * 3).toLocaleString(T.locale,{minimumFractionDigits:1,maximumFractionDigits:1})) : T.started;
  if (p < 1) { if (Math.random() < .15) beep(400 + p * 600, .03); ht = requestAnimationFrame(holdLoop); }
  else { vib([40, 60, 40]); beep(1046, .3, "sine"); const b = hold.getBoundingClientRect(); confetti(b.left + b.width / 2, b.top, 180); setTimeout(holdReset, 2600); }
};
const holdStart = e => { e.preventDefault(); cancelAnimationFrame(ht); hStart = performance.now(); ht = requestAnimationFrame(holdLoop); };
const holdReset = () => { cancelAnimationFrame(ht); holdFill.style.transform = "scaleX(0)"; holdTxt.textContent = T.hold; };
hold.addEventListener("pointerdown", holdStart);
["pointerup", "pointerleave", "pointercancel"].forEach(ev => hold.addEventListener(ev, () => { if (!holdTxt.textContent.startsWith("🎉")) holdReset(); }));
hold.addEventListener("keydown", e => { if ((e.key === " " || e.key === "Enter") && !e.repeat) holdStart(e); });
hold.addEventListener("keyup", () => { if (!holdTxt.textContent.startsWith("🎉")) holdReset(); });
$("#dlBtn").addEventListener("click", e => { const b = e.currentTarget.getBoundingClientRect(); confetti(b.left + b.width / 2, b.top, 120); });

/* ---------- Konfetti ---------- */
const cf = $("#confetti"), cx = cf.getContext("2d");
let bits = [], running = false;
function sizeCf() { cf.width = innerWidth; cf.height = innerHeight; }
sizeCf(); addEventListener("resize", sizeCf);
function confetti(x, y, n) {
  if (reduce) return;
  const cols = ["#18bcf2", "#fbbf24", "#16a34a", "#fca5a5", "#ffffff", "#1f2937"];
  for (let i = 0; i < n; i++) {
    const a = -Math.PI / 2 + (Math.random() - .5) * 1.8, s = 6 + Math.random() * 10;
    bits.push({ x, y, vx: Math.cos(a) * s, vy: Math.sin(a) * s, r: Math.random() * 6, vr: (Math.random() - .5) * .4, w: 8 + Math.random() * 8, h: 5 + Math.random() * 6, c: cols[i % cols.length], life: 1 });
  }
  if (!running) { running = true; requestAnimationFrame(drawCf); }
}
function drawCf() {
  cx.clearRect(0, 0, cf.width, cf.height);
  bits = bits.filter(b => b.life > 0 && b.y < cf.height + 40);
  for (const b of bits) {
    b.vy += .35; b.vx *= .99; b.x += b.vx; b.y += b.vy; b.r += b.vr; b.life -= .006;
    cx.save(); cx.translate(b.x, b.y); cx.rotate(b.r); cx.globalAlpha = Math.max(0, b.life);
    cx.fillStyle = b.c; cx.strokeStyle = "#1f2937"; cx.lineWidth = 1.5;
    cx.fillRect(-b.w / 2, -b.h / 2, b.w, b.h * Math.abs(Math.cos(b.r * 2))); cx.restore();
  }
  if (bits.length) requestAnimationFrame(drawCf); else { running = false; cx.clearRect(0, 0, cf.width, cf.height); }
}

/* ---------- Explosionsansicht: Tablet zerlegt sich beim Scrollen ---------- */
(function buildExplode() {
  const sec = $("#innen"), stage = $("#xvStage"), scene = $("#xvScene"), lines = $("#xvLines"), out = $("#xvOut");
  if (!sec || !stage) return;
  const INK = "#1f2937";
  const plate = fill => `<rect x="2" y="2" width="256" height="166" rx="20" fill="${fill}" stroke="${INK}" stroke-width="4"/>`;
  const anc = (n, x, y) => `<circle data-part="${n}" cx="${x}" cy="${y}" r="1.5" opacity="0"/>`;
  const pins = (x, y, w, h) => { let o = ""; for (let i = 0; i < 5; i++) { const t = 8 + i * (w - 16) / 4;
    o += `<path d="M${x + t} ${y - 7}v7M${x + t} ${y + h}v7M${x - 7} ${y + t}h7M${x + w} ${y + t}h7" stroke="${INK}" stroke-width="3" stroke-linecap="round"/>`; } return o; };
  const L = [
    // Rückseite
    plate("#64748b") + `<g fill="#cbd5e1" stroke="${INK}" stroke-width="2.5"><circle cx="24" cy="24" r="5"/><circle cx="236" cy="24" r="5"/><circle cx="24" cy="146" r="5"/><circle cx="236" cy="146" r="5"/></g>`,
    // Akku
    plate("#e2e8f0") + `<rect x="38" y="36" width="168" height="98" rx="14" fill="#fbbf24" stroke="${INK}" stroke-width="4"/><rect x="206" y="64" width="16" height="42" rx="5" fill="#94a3b8" stroke="${INK}" stroke-width="4"/>
      <path d="M128 50l-26 40h22l-8 30 30-42h-22z" fill="#fff" stroke="${INK}" stroke-width="3.5" stroke-linejoin="round"/>` + anc("battery", 62, 122),
    // Lautsprecher + Mikrofon
    plate("#fffdf7") + `<circle cx="74" cy="85" r="42" fill="#cbd5e1" stroke="${INK}" stroke-width="4"/><circle cx="74" cy="85" r="16" fill="${INK}"/>
      <g fill="${INK}"><circle cx="50" cy="62" r="3"/><circle cx="98" cy="62" r="3"/><circle cx="50" cy="108" r="3"/><circle cx="98" cy="108" r="3"/><circle cx="74" cy="52" r="3"/><circle cx="74" cy="118" r="3"/></g>
      <rect x="176" y="46" width="30" height="56" rx="15" fill="#18bcf2" stroke="${INK}" stroke-width="4"/><path d="M164 88a27 27 0 0 0 54 0M191 115v16M176 131h30" fill="none" stroke="${INK}" stroke-width="4" stroke-linecap="round"/>` + anc("audio", 44, 112),
    // Platine
    plate("#16a34a") + `<path d="M82 50h30v20M160 85h34v16M130 115v36M55 70v50h45" fill="none" stroke="#86efac" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"/>` +
      pins(100, 55, 60, 60) + `<rect x="100" y="55" width="60" height="60" rx="7" fill="${INK}"/><rect x="113" y="68" width="34" height="34" rx="4" fill="#475569"/>` +
      `<rect x="26" y="26" width="58" height="44" rx="7" fill="#e0f6fe" stroke="${INK}" stroke-width="3.5"/><path d="M40 46a22 22 0 0 1 30 0M46 53a13 13 0 0 1 18 0" fill="none" stroke="${INK}" stroke-width="3.5" stroke-linecap="round"/><circle cx="55" cy="60" r="3" fill="${INK}"/>` +
      `<rect x="178" y="100" width="56" height="46" rx="7" fill="#fff" stroke="${INK}" stroke-width="3.5"/><path d="M197 113l18 19-9 9v-36l9 9-18 19" fill="none" stroke="#18bcf2" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round"/>` +
      `<rect x="104" y="148" width="52" height="18" rx="9" fill="#94a3b8" stroke="${INK}" stroke-width="3.5"/>` +
      anc("cpu", 150, 70) + anc("wifi", 40, 48) + anc("bt", 222, 123) + anc("usb", 118, 158),
    // Display mit Gesicht
    `<rect x="2" y="2" width="256" height="166" rx="20" fill="${INK}"/><rect x="14" y="15" width="232" height="140" rx="10" fill="#fff"/>
      <circle cx="130" cy="8.5" r="3.5" fill="#18bcf2"/>
      <circle cx="96" cy="72" r="13" fill="${INK}"/><circle cx="164" cy="72" r="13" fill="${INK}"/><circle cx="100" cy="68" r="4" fill="#fff"/><circle cx="168" cy="68" r="4" fill="#fff"/>
      <circle cx="68" cy="100" r="11" fill="#fca5a5" opacity=".75"/><circle cx="192" cy="100" r="11" fill="#fca5a5" opacity=".75"/>
      <path class="m1" d="M94 100Q130 136 166 100Z" fill="${INK}"/><ellipse class="m2" cx="130" cy="112" rx="11" ry="14" fill="${INK}" style="display:none"/>` + anc("cam", 130, 8.5) + anc("display", 214, 50)
  ];
  const layers = L.map(inner => {
    const d = document.createElement("div"); d.className = "xl";
    d.innerHTML = `<div class="xl-t" style="transform:translateZ(-10px)"></div><div class="xl-t" style="transform:translateZ(-5px)"></div><svg viewBox="0 0 260 170" width="260" height="170">${inner}</svg>`;
    scene.appendChild(d); return d;
  });
  const m1 = scene.querySelector(".m1"), m2 = scene.querySelector(".m2");
  const NS = "http://www.w3.org/2000/svg";
  const labs = $$(".xv-lab", stage).map((el, i) => {
    const path = document.createElementNS(NS, "path"), dot = document.createElementNS(NS, "circle");
    dot.setAttribute("r", 5); lines.append(path, dot);
    return { el, i, path, dot, a: scene.querySelector(`[data-part="${el.dataset.for}"]`), side: el.dataset.side, rot: (i % 2 ? 2 : -2) };
  });
  const cl = x => Math.min(1, Math.max(0, x));
  const ease = x => { x = cl(x); return x < .5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2; };
  const back = x => { x = cl(x); const c = 1.7; return 1 + (c + 1) * Math.pow(x - 1, 3) + c * Math.pow(x - 1, 2); };
  let queued = false;
  function update() {
    queued = false;
    const r = sec.getBoundingClientRect(), total = r.height - innerHeight;
    if (!reduce && (r.bottom < -50 || r.top > innerHeight + 50)) return;
    const p = reduce || total <= 0 ? .6 : cl(-r.top / total);
    const e = ease((p - .05) / .28) * (1 - ease((p - .8) / .17));
    const sw = stage.clientWidth, sh = stage.clientHeight, small = sw < 520;
    const sExp = Math.min(1.1, sw / (small ? 640 : 700), sh / (small ? 620 : 600)), sFront = Math.min(1.5, sw / 330, sh / 300);
    const s = sFront + (sExp - sFront) * e;
    const gap = small ? 150 : 108, n = layers.length;
    scene.style.transform = `scale(${s.toFixed(3)}) rotateX(${(57 * e).toFixed(2)}deg) rotateZ(${(-6 - 28 * e).toFixed(2)}deg)`;
    layers.forEach((l, i) => l.style.transform = `translateZ(${((i - (n - 1) / 2) * gap * e + i * .6).toFixed(2)}px)`);
    const wow = e > .4; m1.style.display = wow ? "none" : ""; m2.style.display = wow ? "" : "none";
    // Beschriftungen an ihre Bauteile hängen
    const sr = stage.getBoundingClientRect(), pad = small ? 6 : 14, hide = cl((p - .775) / .04);
    const col = { l: [], r: [] };
    for (const b of labs) {
      const ar = b.a.getBoundingClientRect();
      b.cx = ar.left + ar.width / 2 - sr.left; b.cy = ar.top + ar.height / 2 - sr.top;
      b.w = b.el.offsetWidth; b.h = b.el.offsetHeight;
      b.v = reduce ? 1 : cl((p - (.24 + b.i * .045)) / .06) * (1 - hide);
      b.x = b.side === "l" ? pad : sw - pad - b.w; b.y = b.cy - b.h / 2;
      col[b.side].push(b);
    }
    for (const side of ["l", "r"]) {
      const c = col[side].sort((a, b) => a.y - b.y);
      for (let i = 1; i < c.length; i++) c[i].y = Math.max(c[i].y, c[i - 1].y + c[i - 1].h + 10);
      let bottom = sh - 6;
      for (let i = c.length - 1; i >= 0; i--) { c[i].y = Math.min(c[i].y, bottom - c[i].h); bottom = c[i].y - 10; }
    }
    for (const b of labs) {
      const k = back(b.v);
      b.el.style.opacity = cl(b.v * 3).toFixed(2);
      b.el.style.transform = `translate(${b.x.toFixed(1)}px,${b.y.toFixed(1)}px) scale(${(.4 + .6 * k).toFixed(3)}) rotate(${b.rot}deg)`;
      const lx = b.side === "l" ? b.x + b.w - 2 : b.x + 2, ly = b.y + b.h / 2;
      b.path.setAttribute("d", `M${lx.toFixed(1)} ${ly.toFixed(1)}L${b.cx.toFixed(1)} ${b.cy.toFixed(1)}`);
      b.dot.setAttribute("cx", b.cx.toFixed(1)); b.dot.setAttribute("cy", b.cy.toFixed(1));
      b.path.style.opacity = b.dot.style.opacity = cl(b.v * 2 - .6).toFixed(2);
    }
    out.style.opacity = reduce ? 1 : cl((p - .9) / .06).toFixed(2);
    out.style.transform = `translateY(${((1 - cl((p - .9) / .06)) * 14).toFixed(1)}px)`;
  }
  const ask = () => { if (!queued) { queued = true; requestAnimationFrame(update); } };
  addEventListener("scroll", ask, { passive: true }); addEventListener("resize", ask);
  document.fonts && document.fonts.ready.then(ask);
  update();
})();

/* ---------- kleines Easter Egg: Konami → alle Sticker tanzen ---------- */
const k = ["ArrowUp","ArrowUp","ArrowDown","ArrowDown","ArrowLeft","ArrowRight","ArrowLeft","ArrowRight","b","a"]; let ki = 0;
addEventListener("keydown", e => { ki = e.key === k[ki] ? ki + 1 : 0; if (ki === k.length) { ki = 0; $$(".sticker").forEach(s => s.style.animation = "jig .3s ease-in-out infinite"); confetti(innerWidth / 2, innerHeight / 2, 300); } });
})();

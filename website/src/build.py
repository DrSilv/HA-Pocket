import json, os, re, html, sys, hashlib
sys.path.insert(0, os.path.dirname(__file__))
from i18n_de_en import DE, EN
from i18n_fr_es import FR, ES
from i18n_it_nl_pl import IT, NL, PL
from i18n_uk_fi_is import UK, FI, IS
from i18n_sv_nb_da import SV, NB, DA
from i18n_el_pt_cs_tr import EL, PT, CS, TR
from i18n_house import HOUSE
from i18n_extra import EXTRA, KEYS as EX_KEYS
from i18n_explode import EXPLODE, KEYS as XV_KEYS

SITE = os.environ.get("SITE", "https://ha-pocket.de")
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "public")
# (Ordner/Kürzel, Name in der Sprache selbst, Texte) – Russisch bewusst nicht
LANGS = [("de", "Deutsch", DE), ("en", "English", EN), ("uk", "Українська", UK), ("fr", "Français", FR),
         ("es", "Español", ES), ("it", "Italiano", IT), ("pt", "Português", PT), ("nl", "Nederlands", NL),
         ("pl", "Polski", PL), ("cs", "Čeština", CS), ("da", "Dansk", DA), ("sv", "Svenska", SV),
         ("nb", "Norsk", NB), ("fi", "Suomi", FI), ("is", "Íslenska", IS), ("el", "Ελληνικά", EL),
         ("tr", "Türkçe", TR)]
tpl = open(os.path.join(os.path.dirname(__file__), "template.html")).read()

for code, _, d in LANGS:
    d["house_label"], d["house_hint"] = HOUSE[code]
    d.update(zip(XV_KEYS, EXPLODE[code]))
    assert len(EXTRA[code]) == len(EX_KEYS), code
    d.update(zip(EX_KEYS, EXTRA[code]))

for k in DE:
    for code, _, d in LANGS:
        assert k in d, (code, k)

def path_of(code): return "/" if code == "de" else f"/{code}/"

def h1(s):
    out, plain, delay = [], [], .05
    for w in s.split(" "):
        cls = "word"
        if w.startswith("*") and w.endswith("*"): cls += " hl"; w = w[1:-1]
        elif w.startswith("_") and w.endswith("_"): cls += " hl y"; w = w[1:-1]
        plain.append(w)
        out.append(f'<span class="{cls}" style="animation-delay:{delay:.2f}s">{w}</span>')
        delay += .1
    return "\n        ".join(out), " ".join(plain).replace("- ", "-")

hreflang = "\n".join(f'<link rel="alternate" hreflang="{c}" href="{SITE}{path_of(c)}">' for c, _, _ in LANGS) + \
           f'\n<link rel="alternate" hreflang="x-default" href="{SITE}/en/">'

AUTOLANG = """<script>(function(){try{var L=__LCODES__,s=localStorage.getItem("lang");if(s){if(s!=="de"&&L.indexOf(s)>-1)location.replace(s+"/");return}var n=(navigator.languages||[navigator.language||""]);for(var i=0;i<n.length;i++){var c=(n[i]||"").slice(0,2).toLowerCase();if(c==="no"||c==="nn")c="nb";if(c==="de")return;if(L.indexOf(c)>-1){location.replace(c+"/");return}}location.replace("en/")}catch(e){}})();</script>"""

AUTOLANG = AUTOLANG.replace("__LCODES__", json.dumps([c for c, _, _ in LANGS if c != "de"]))

_a = os.path.join(OUT, "assets")
VER = hashlib.sha1(b"".join(open(os.path.join(_a, f), "rb").read() for f in ("style.css", "app.js"))).hexdigest()[:8]

for code, name, d in LANGS:
    b = "" if code == "de" else "../"
    words, plain = h1(d["h1"])
    opts = "".join(f'<option value="{c}" data-href="{b}{"" if c=="de" else c+"/"}"{" selected" if c==code else ""}>{n}</option>' for c, n, _ in LANGS)
    js = dict(d["js"], chkOk=d["chk_ok"], chkMaybe=d["chk_maybe"], chkNo=d["chk_no"], chkPc=d["chk_pc"])
    v = dict(d)
    v.update(v=VER, lang=code, b=b, site=SITE, path=path_of(code), hreflang=hreflang,
             autolang=AUTOLANG if code == "de" else "", js=json.dumps(js, ensure_ascii=False),
             langopts=opts, h1_words=words, h1_plain=html.escape(plain.replace("<br>", " ")),
             marquee="".join(f"<span>{m}</span>" for m in d["marquee"]),
             ready_html=html.escape(js["ready"]), flash_btn=js["flash"], hold=js["hold"],
             t_charging=js["charging"],
             img1="seite-uebersicht.jpg" if code == "de" else "page-overview.jpg",
             img2="seite-display.jpg" if code == "de" else "page-display.jpg",
             img3="seite-akku.jpg" if code == "de" else "page-battery.jpg",
             img4="seite-zigbee-mqtt.jpg" if code == "de" else "page-zigbee-mqtt.jpg",
             guide="docs/ANLEITUNG.md" if code == "de" else "docs/GUIDE.en.md",
             imprint_href="impressum.html", privacy_href="datenschutz.html" if code == "de" else "en/privacy.html")
    out = re.sub(r"\{\{(\w+)\}\}", lambda m: str(v[m.group(1)]), tpl)
    assert "{{" not in out
    dst = os.path.join(OUT, "" if code == "de" else code)
    os.makedirs(dst, exist_ok=True)
    open(os.path.join(dst, "index.html"), "w").write(out)

# sitemap + robots
open(os.path.join(OUT, "sitemap.xml"), "w").write(
    '<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n' +
    "".join(f"  <url><loc>{SITE}{path_of(c)}</loc></url>\n" for c, _, _ in LANGS) + "</urlset>\n")
open(os.path.join(OUT, "robots.txt"), "w").write(f"User-agent: *\nAllow: /\nSitemap: {SITE}/sitemap.xml\n")
print("built", SITE)

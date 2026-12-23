#!/usr/bin/env python3
"""Prüft die Komplett-Sicherung eines Zigbee-ESP (4 MB, per esptool gelesen), bevor er neu geflasht wird.

  python3 esp_sicherung_pruefen.py sicherung1.bin sicherung2.bin zigbee-c6-factory.bin
  python3 esp_sicherung_pruefen.py --danach sicherung1.bin nachher.bin zigbee-c6-factory.bin

Erster Aufruf (vor dem Schreiben): beide Sicherungen gleich? Liegen Zigbee-Netz und Bluetooth-Schlüssel dort,
wo die neue Firmware sie erwartet, und rührt das Schreiben ab 0x0 sie nicht an?
Zweiter Aufruf (nach dem Schreiben, vor dem ersten Start): Netz und Schlüssel unverändert, Firmware angekommen?

Liest nur, schreibt nichts. Die Sicherung enthält den Bluetooth-Schlüssel und den Zigbee-Netzschlüssel:
nicht weitergeben, nicht ins Repo legen. Rückgabe 0 = alles in Ordnung, 1 = nicht flashen.
"""
import struct
import sys

FLASH = 4 * 1024 * 1024
SECTOR = 0x1000
KEEP = ("zb_storage", "zb_fct", "hap_key")   # muss an derselben Stelle bleiben und unberührt sein


def table(img):
    """Partitionstabelle ab 0x8000: {name: (start, größe)}"""
    out = {}
    for i in range(0x8000, 0x8C00, 32):
        e = img[i:i + 32]
        if e[:2] != b"\xaa\x50":
            break
        start, size = struct.unpack("<II", e[4:12])
        out[e[12:28].rstrip(b"\0").decode("ascii", "replace")] = (start, size)
    return out


def version(img, start):
    """Versionstext aus der App-Beschreibung (hinter Image- und Segmentkopf)."""
    d = img[start + 0x20:start + 0x120]
    return d[16:48].rstrip(b"\0").decode("ascii", "replace") if d[:4] == b"\x32\x54\xcd\xab" else None


def main(argv):
    after = argv[:1] == ["--danach"]
    if after:
        argv = argv[1:]
    if len(argv) != 3:
        print(__doc__)
        return 1
    one, two, new = (open(p, "rb").read() for p in argv)
    bad = 0

    def check(ok, good, wrong):
        nonlocal bad
        print(("  ok     " if ok else "  FEHLER ") + (good if ok else wrong))
        bad += not ok
        return ok

    if not check(len(one) == len(two) == FLASH, "beide Dateien sind 4 MB groß", f"Größe {len(one)} / {len(two)}, erwartet {FLASH}"):
        return 1
    if not check(new[:1] == b"\xe9" and new[12:14] == b"\x0d\x00", "neue Firmware ist für den ESP32-C6", "neue Firmware ist kein Image für den ESP32-C6"):
        return 1
    old_t, new_t = table(one), table(new)
    end = -(-len(new) // SECTOR) * SECTOR     # gelöscht wird in ganzen 4-KB-Blöcken
    print(f"  Firmware: {version(one, 0x20000)} -> {version(new, 0x20000)}, geschrieben wird 0x0 bis 0x{end:x}")
    check("ota_1" in new_t, "neue Firmware hat den zweiten Platz für Bluetooth-Updates", "neue Firmware kann KEIN Update über Bluetooth")
    for n in KEEP:
        if not check(n in old_t and old_t.get(n) == new_t.get(n), f"{n} liegt alt und neu an derselben Stelle",
                     f"{n} liegt anders: alt {old_t.get(n)}, neu {new_t.get(n)}"):
            continue
        s, z = old_t[n]
        check(s >= end, f"{n} wird nicht überschrieben", f"{n} würde überschrieben (ab 0x{s:x})")
        if after:
            check(one[s:s + z] == two[s:s + z], f"{n} ist unverändert", f"{n} hat sich verändert")
    if "zb_storage" in old_t:
        s, z = old_t["zb_storage"]
        check(set(one[s:s + z]) != {0xFF}, "Zigbee-Netz ist in der Sicherung", "Zigbee-Speicher ist leer")
    if "hap_key" in old_t:
        s = old_t["hap_key"][0]
        check(one[s:s + 5] == b"HAPK\x01", "Bluetooth-Schlüssel ist in der Sicherung", "kein Bluetooth-Schlüssel gefunden")
    if after:
        check(two[:len(new)] == new, "neue Firmware ist vollständig angekommen", "neue Firmware ist nicht richtig angekommen")
    else:
        check(one == two, "beide Sicherungen sind gleich", "die zwei Sicherungen unterscheiden sich, bitte neu lesen")
    print("\nERGEBNIS: " + ("alles in Ordnung" if not bad else f"{bad} Problem(e) – NICHT weitermachen"))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

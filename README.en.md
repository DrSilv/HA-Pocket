<p align="center"><img src="docs/img/banner.svg" alt="HA-Pocket – Home Assistant, Zigbee, ESP32-C6, Android" width="100%"></p>

<p align="center"><a href="README.md">Deutsch</a> · <b>English</b> · 🌐 <a href="https://ha-pocket.de/en/">ha-pocket.de</a></p>

# HA-Pocket

**Turn your old phone or tablet into a smart home hub.**
HA-Pocket runs the real Home Assistant server as a normal Android app – no root, no extra computer,
no command line. Add an ESP32-C6 for a few euros and you get Zigbee as well.

> **Unofficial community project.** HA-Pocket is not affiliated with, endorsed by or sponsored by
> Home Assistant, Nabu Casa or the Open Home Foundation.

> **Status: beta.** It runs around the clock for us, but it is still young. Please set up backups.
>
> **🙋 Testers wanted!** Try it and tell us how it runs on your device – see [below](#testers-wanted--tell-us-how-it-runs-for-you).

---

## The two big things

### 1. Home Assistant directly on Android

- **Install the app, hold “Start”, done.** The app downloads the official Home Assistant image
  (the same one used for Docker) and sets everything up by itself – about 4–6 minutes.
- **No root, no Termux, no Raspberry Pi.**
- **Stays on:** runs as a foreground service with the screen off, and comes back by itself after a
  reboot or a crash.
- **Updates as usual:** an update entry appears in Home Assistant – tap it, done. Your settings
  are kept.

### 2. Zigbee with an ESP32-C6 – flashed straight from the app ⚡

<p align="center"><img src="docs/img/esp32-flash.svg" alt="1: plug the ESP32-C6 into USB-C. 2: flash it in the app. 3: unplug – Zigbee runs over Bluetooth." width="100%"></p>

**This is the part we are proud of:** an ESP32-C6 costs a few euros – and HA-Pocket turns it into
a Zigbee radio in about 12 seconds. No PC, no flashing tool, no buttons to hold on the board.

1. **Plug in:** connect the ESP32-C6 to your phone or tablet with USB-C.
2. **Flash:** tap **“ESP”** in the app, then **“Flash”**. The firmware is already inside the app.
3. **Unplug:** power the ESP from any USB charger – anywhere in your home where Zigbee reception
   is good. It connects to your device **over Bluetooth** by itself.

What happens behind the scenes:

- **Encrypted and paired to your device only:** while flashing, the app writes a secret key to the
  ESP. The Bluetooth link is authenticated (HMAC-SHA256) and encrypted (AES-256-GCM). Another
  phone cannot connect.
- **No cable in operation:** the ESP does not need to stay on the phone. In our test it ran 5 m
  away behind a brick wall without a single dropout.
- **Everything included:** Zigbee2MQTT and the Mosquitto MQTT broker are set up automatically.
- **Fast:** switching typically takes 0.1–0.2 seconds.
- **Nothing is locked:** the ESP can be reflashed with other firmware at any time.

<p align="center"><img src="docs/img/aufbau.svg" alt="Architecture: phone with Home Assistant, Zigbee2MQTT and Mosquitto – Bluetooth to the ESP32-C6 – Zigbee to your devices." width="100%"></p>

---

## New: the HA-Pocket page in Home Assistant

HA-Pocket gets its own place in the Home Assistant sidebar. It shows how the device is doing at a
glance and holds every setting for the tablet on your wall.

<table>
<tr>
<td width="50%"><img src="docs/img/page-overview.jpg" alt="Overview: battery, battery temperature, free storage, Zigbee radio, screen and updates." width="100%"><br><b>Overview</b> – battery, storage, Zigbee radio and updates at a glance.</td>
<td width="50%"><img src="docs/img/page-display.jpg" alt="Display: standby with dimmed clock, date and three custom values in the preview." width="100%"><br><b>Standby for the wall panel</b> – black and very dim, a tap wakes it. Optionally with a dimmed clock and up to three values of your choice.</td>
</tr>
<tr>
<td><img src="docs/img/page-battery.jpg" alt="Battery protection: choose the plug on the charger, charge from 30 percent up to 80 percent." width="100%"><br><b>Battery protection</b> – a switchable plug on the charger keeps the battery between two limits. No automation needed.</td>
<td><img src="docs/img/page-zigbee-mqtt.jpg" alt="Zigbee and MQTT: radio connected, MQTT on the network with address and users." width="100%"><br><b>Zigbee &amp; MQTT</b> – radio status and the built-in MQTT server for other devices on your Wi-Fi, with user and password only.</td>
</tr>
</table>

*The screenshots show sample data.*

---

## What else is inside

- **Voice assistant with wake word (beta):** “Hey Jarvis, …” – the device detects the wake word itself,
  without internet; you can upload your own, too. Answers come from the AI of your choice: Google Gemini,
  OpenAI, Claude, OpenRouter or Mistral – paste a key, pick a model, done.
- **Wall panel mode:** full screen without bars – the tablet on the wall shows just your
  dashboard. Screen on/off, brightness and standby can be controlled from Home Assistant.
- **Its own Home Assistant integration:** discovered automatically (“Discovered: HA-Pocket”),
  showing battery, battery temperature, charging, Zigbee link, free storage and updates.
- **Backups:** through Home Assistant itself, for example to OneDrive (just sign in).
- **Community extensions:** through the Marketplace built into Home Assistant.
- **No data collection:** HA-Pocket sends nothing to us.

## What you need

| | |
|---|---|
| **Device** | Android 8 or newer, 64-bit (arm64), 3 GB RAM or more |
| **Storage** | about 3 GB free |
| **For Zigbee** | an ESP32-C6 board with USB-C and a USB charger for it |
| **Ideally** | keep the device on its charger |

> **Important: 64-bit devices only.** Older 32-bit phones (e.g. Samsung Galaxy J5 and many devices up to around 2016) are not supported – Android then just says “App not installed”. To check your device, use an app like “CPU-Z”: under “Kernel architecture” or “ABI” it must say “arm64-v8a”.

> **“App not installed” on a 64-bit device?** Usually Play Protect or, on Samsung, **Auto Blocker** (Settings → Security and privacy → Auto Blocker) is blocking the installation. Turn it off briefly, install the app, then turn it back on. Details in the [guide](docs/GUIDE.en.md).

Tested on: Motorola moto g05 (Android 15), Redmi Pad 2 (Android 16), ZTE Blade A7 (Android 8.1).

## Testers wanted – tell us how it runs for you

HA-Pocket is an **open beta**. It runs reliably for us, but so far on three devices only – every
report from another phone or tablet helps a lot.

**Especially interesting:** Samsung, Google Pixel, Xiaomi, Motorola, Huawei/Honor, Oppo/OnePlus –
running Android 11 to 16. If you have an **ESP32-C6** lying around: please test Zigbee too!

**How to give feedback:** [open an issue](../../issues/new) – even if everything just worked.
Please include:

- Device and Android version
- What worked and what did not? (setup, running overnight, Zigbee, updates)
- For problems: the last lines of the app's log

## Get started

1. **[Download HA-Pocket.apk](../../releases/tag/aktuell)** and install it.
2. Open the app and **hold “Start” for 3 seconds**.
3. The welcome screen walks you through the rest.

The full guide with every step and the usual pitfalls: **[docs/GUIDE.en.md](docs/GUIDE.en.md)**

The app is in English unless your phone is set to German. The Home Assistant integration follows the
language set in Home Assistant.

## Known limits

- **No add-ons, no Supervisor.** HA-Pocket is equivalent to “Home Assistant Container”. What you
  would otherwise run as add-ons (Zigbee2MQTT, Mosquitto) is built into the app.
- **Not on the Play Store.** The technique behind it (a Linux inside the app folder) is not
  allowed there. Android therefore warns about an “unknown app” during installation.
- **USB Zigbee sticks** are not supported – that is what the ESP32-C6 is for.
- **Bluetooth devices in Home Assistant** (the Bluetooth integration) do not work yet.
- **A phone is not a server:** battery, heat and vendor power saving need a little attention –
  the guide shows what matters.

## Contributing & help

- Bugs and wishes: **[Issues](../../issues)** – please include device, Android version and the
  log from the app.
- For developers: **[docs/ENTWICKLUNG.md](docs/ENTWICKLUNG.md)** (German), plans in [ROADMAP.md](ROADMAP.md).

## License

- Our code: **Apache License 2.0** (`LICENSE`, `NOTICE`)
- Firmware in `firmware/`: MIT (based on [esp-coordinator](https://github.com/tostmann/esp-coordinator))
- Third-party components such as proot (GPL-2.0) and talloc (LGPL-3.0), including where to get
  their source: [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md) – also in the app under
  Help → “About HA-Pocket & licenses”.

“Home Assistant” is a trademark of its respective owner.

## Thanks to

[Home Assistant](https://www.home-assistant.io) · [Zigbee2MQTT](https://www.zigbee2mqtt.io) ·
[Mosquitto](https://mosquitto.org) · [proot / Termux](https://github.com/termux/proot) ·
[esp-coordinator](https://github.com/tostmann/esp-coordinator) · and the projects that showed the way:
[proot-distro](https://github.com/termux/proot-distro),
[HomeAssistant-Termux](https://github.com/huytungst/HomeAssistant-Termux),
[Home-Assistant-For-Android](https://github.com/clutchthrower/Home-Assistant-For-Android)

---

<p align="center"><a href="https://github.com/DrSilv"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/img/drsilv-dunkel.svg"><img src="docs/img/drsilv-hell.svg" alt="DrSilv" height="36"></picture></a><br><sub>A project by DrSilv</sub></p>

<p align="center"><img src="img/banner.svg" alt="HA-Pocket" width="100%"></p>

# Guide

[Deutsche Fassung](ANLEITUNG.md) · [Back to the overview](../README.en.md) · 🌐 [ha-pocket.de](https://ha-pocket.de/en/)

From installation to your first Zigbee device. Allow about **20 minutes** in total.
The app's buttons are currently labelled in German; this guide uses the German labels in quotes.

---

## What you need

- A phone or tablet with **Android 8 or newer**, a 64-bit **ARM** processor (almost all phones and
  tablets have one), **3 GB RAM** or more
- About **3 GB of free storage** and Wi-Fi
- For Zigbee: an **ESP32-C6 board with USB-C**, a matching cable and a USB charger

**Chromebooks are not supported.** Most Chromebooks have an Intel or AMD processor. The app can be
installed there, but Home Assistant won't start. On a Chromebook you can run Home Assistant in the
built-in Linux environment instead (“Home Assistant Container”).

## 1. Install

1. On the device, download **[HA-Pocket.apk](../../../releases/tag/aktuell)** and tap it.
2. Android asks whether your browser may install apps → **allow**.
3. Tap **Install**.

> **Play Protect wants to scan the app?** That is normal: HA-Pocket is not on the Play Store, so
> Google does not know it yet and checks it during installation – once for every update, too.
> Just tap **“Scan app”** and wait a moment; the installation then continues. If Play Protect
> blocks instead: “More details” → “Install anyway”. The app's source code is open in this repository.

> **Samsung: installation fails or “App not installed”?** Usually **Auto Blocker** is stopping apps
> from unknown sources: Settings → Security and privacy → Auto Blocker → turn it off, install the app,
> then you can turn it back on. If that does not help, pause Play Protect for a moment
> (Play Store → profile picture → Play Protect → gear icon).

## 2. First start

1. Open the app. The welcome screen shows the key steps – you can reopen it any time with **“Hilfe”**.
2. **Hold “Start” for 3 seconds.** (Start and stop need a long press on purpose.)
3. The app downloads Home Assistant (about 660 MB) and sets it up. This takes **4–6 minutes**;
   the log shows the progress. If the download is interrupted, it resumes on the next start.
4. When the top line says **“Home Assistant läuft”**, tap **“Oberfläche”** (interface).

## 3. Keep the device awake

Android likes to put apps to sleep. For a server that is fatal, so these settings matter:

- **Battery:** button **“Akku”** in the app → “Don't optimise” / “No restrictions”.
- Allow the HA-Pocket **notification** – it keeps the service alive.
- Allow **autostart** if your vendor has such a switch (Xiaomi, Huawei, Oppo …).
- Ideally keep the device **on its charger**.

<details>
<summary><b>Xiaomi / Redmi / POCO (HyperOS, MIUI)</b></summary>

1. Settings → Apps → HA-Pocket → turn on **Autostart**.
2. In the same place, **Battery saver** → **No restrictions**.

Without these two switches the system stops the app after a while.
</details>

## 4. Set up Home Assistant

1. Home Assistant walks you through onboarding. **Create the user account right away** – Home
   Assistant is reachable on your whole Wi-Fi, and until an account exists anyone on the network
   could create it.
2. **Add the integration:** Settings → Devices & services. At the top you see
   **“Discovered: HA-Pocket”** → **Add**. You then get the device “HA-Pocket” with battery,
   updates, Zigbee link and more.
3. **From other devices:** open `http://<device-IP>:8123` in a browser. The address is shown on
   the third page of the help screen.

## 5. Zigbee with the ESP32-C6

<p align="center"><img src="img/esp32-flash.svg" alt="Plug in, flash, unplug" width="100%"></p>

### Flash (once, about a minute)

1. Plug the **ESP32-C6 into the phone or tablet with USB-C**. Android asks whether HA-Pocket may
   access the USB device → **allow**.
2. In the app tap **“ESP”** → **“Flashen”**.
3. After about **12 seconds** the log reports that the flash was verified and succeeded.
4. **Unplug** the ESP and power it from any **USB charger**. Put it where your Zigbee devices are
   within reach – it only has to stay within Bluetooth range of the phone.

That's it. The app now sets up Zigbee2MQTT and the MQTT broker by itself (one to two minutes the
first time) and connects to the ESP over Bluetooth.

> **Good to know**
> - While flashing, the ESP receives a **secret key** that matches this installation only. If you
>   move to another phone or reinstall the app, simply **flash the ESP again**.
> - Some phones do not supply power on USB (no “OTG”). The app then cannot see the ESP – use
>   another device for flashing, or a powered USB hub.
> - If flashing fails: unplug, plug in again, retry.

### Connect it in Home Assistant

1. Settings → Devices & services → **Add integration** → **MQTT**.
2. Broker **`127.0.0.1`**, port **`1883`**, leave user and password empty.

### Pair devices

1. Tap **“Zigbee”** in the app – this opens the Zigbee2MQTT interface.
2. Turn on **Permit join** at the top.
3. Put your Zigbee device into pairing mode (usually: hold its button for 5 seconds until it blinks).
4. The device shows up in Zigbee2MQTT and shortly after in Home Assistant.

### If Zigbee feels sluggish: check the channel

Wi-Fi and Zigbee share the same band. If your Wi-Fi uses **channel 1**, it interferes with the
default Zigbee channel 11 – switching then takes seconds instead of tenths of a second. From
version 0.1.110 on, HA-Pocket therefore sets up new Zigbee networks on **channel 25**. If you set
up Zigbee with an older version, change the channel to 25 in Zigbee2MQTT (Settings → Advanced).
Note that all Zigbee devices must be paired again afterwards.

### MQTT for other devices on your Wi-Fi (from 0.1.113)

The bundled MQTT server (Mosquitto) normally serves only the device itself. If another device on
your Wi-Fi needs an MQTT server (a battery storage unit, for example), open the page
**“HA-Pocket” → “Zigbee & MQTT”** in Home Assistant (or long-press “Zigbee” in the app): switch on
“Allow MQTT on the network” and create a user with a password. The server is then
reachable at the device’s Wi-Fi address on port 1883 – from outside only with user and password.
Home Assistant and Zigbee2MQTT on the device keep working as before.

## 6. Backups

A phone can be dropped or die. Set up a backup **off the device**:

1. In Home Assistant: Settings → System → **Backups** → enable automatic backups.
2. We recommend **OneDrive** as the location: add the “OneDrive” integration, sign in, done.
3. Keep the backup **encryption key** that Home Assistant shows you in a safe place.

After moving to a new device: install HA-Pocket, restore the backup in Home Assistant, flash the
ESP again.

## 7. Wall panel

With the tablet on the wall, tap **“Panel”**: Home Assistant fills the whole screen, without any
bars. The round button at the **bottom right** leaves the mode.

The first time, the app asks for the “device admin” permission. It is only needed so that Home
Assistant can turn the **screen off**. Turning it on and setting the brightness work without it.
In Home Assistant, the device “HA-Pocket” offers the light **“Screen”** and the switch
**“Keep screen on”**.

### The “HA-Pocket” page in Home Assistant

The Home Assistant sidebar has an entry **“HA-Pocket”** (for administrators). It holds every
setting for the device. In panel mode the sidebar is hidden – open the page from a PC or phone, or
leave panel mode for a moment.

<p align="center"><img src="img/page-display.jpg" alt="HA-Pocket page, display section: standby with preview." width="80%"></p>

### Standby

In the **Display** section you switch on **standby**: after the chosen time without touch the screen
turns black and very dim. It stays awake for touch – **a tap wakes it at once**. Instead of plain
black you can pick a **heavily dimmed clock** with date and up to **three values of your choice**
(indoor and outdoor temperature, for example). The labels are yours to choose.

For automations the device “HA-Pocket” offers the switch **“Standby”** – a presence sensor can put
the tablet to sleep and wake it again.

### Battery protection

A device that is always on the charger sits at 100 % all the time – that ages the battery quickly
and can make it swell. In the **Battery** section you choose a **switchable plug** (or USB relay) on
the charger and two limits, for example 30 % and 80 %. HA-Pocket then switches the charger by
itself – no automation needed.

- If the battery level is unknown, it charges to be safe.
- If the device does not charge although the plug is on, you get a warning (wrong plug?).
- If your device has its own charge protection (“only up to 60 %”), set the upper limit below it.

### Voice assistant with wake word (beta)

The device can listen for a wake word and then answer your question – like a smart speaker. You set
everything up on the “HA-Pocket” page in the **Voice** section:

1. **Wake word:** turn on “Listen for the wake word” and pick one (“Hey Jarvis”, “Okay Nabu”, “Hey Mycroft”).
   It is detected on the device itself, without internet. The first time, Android asks for the microphone
   on the device.
2. **Own wake word (optional):** under “Own wake word” → **“Upload …”** select the `.tflite` file and its
   `.json` together (a microWakeWord model, as ESPHome uses). It is selected right away and can be removed again.
3. **AI assistant:** pick a provider (**Google Gemini, OpenAI, Claude, OpenRouter or Mistral**), paste your
   API key, **“Load models”**, choose a model, **“Set up”**. HA-Pocket sets up the matching integration in Home
   Assistant and creates the **“HA-Pocket”** assistant. The first time this can take a few minutes. The key
   stays in your Home Assistant.
4. Below that you choose who **answers**, who **listens** (speech → text) and who **speaks** (text → speech).
   Gemini and OpenAI can do all three; Claude, OpenRouter and Mistral only answer – for listening and speaking,
   also set up Gemini or OpenAI.
5. Turn on **“Listen and answer after the wake word”**. **“Listen now”** lets you try it without the wake word.

Simple commands like “turn on the light” are handled by Home Assistant itself without asking the AI – that
is faster. Saying the wake word interrupts an answer, a tap cancels it.

### Timers and alarms (from 0.1.134)

- **Timers by voice** (needs the voice assistant): “Set a timer for 10 minutes”, “How much time is left?”,
  “Cancel the timer”. Running timers show at the top of the screen, ✕ cancels. It rings when done, “Stop” ends it.
- **Alarm clock:** “HA-Pocket” → “Alarm & timer” → “Add alarm”, pick the time and weekdays (without weekdays it
  rings once). Under “Ringing”: alarm tone or beeps, how fast it gets louder, volume, snooze.
  The alarm rings on the device itself, even while Home Assistant restarts or the internet is down.
- Home Assistant gets a “Next alarm” sensor.

### Motion sensor and illuminance (from 0.1.135)

- **Camera as motion sensor** (off by default): “HA-Pocket” → “Display” → “Motion sensor”. When you switch it on,
  the app asks once for camera permission (open HA-Pocket on the device). Home Assistant gets “Motion”; optionally
  motion wakes the display from standby. No pictures are stored or sent. Other apps can't use the camera meanwhile.
- **Illuminance:** if the device has a light sensor, “Illuminance” (lx) appears in Home Assistant.

## 8. Updates

- **Home Assistant:** the device “HA-Pocket” has the update entry **“Home Assistant”**. Tap
  “Install” – the app downloads the new version and restarts. It takes a few minutes; settings,
  devices and history are kept. Mosquitto is updated along with it.
- **Zigbee2MQTT:** its own update entry **“Zigbee2MQTT”** once Zigbee is set up. The
  new version comes straight from the Zigbee2MQTT project, so it knows the newest devices. Before
  updating, HA-Pocket makes a backup and saves the Zigbee2MQTT data. If the new version does not
  start, the old one runs again automatically. The Zigbee network and the ESP32-C6 stay as they are –
  nothing needs to be paired again. The update takes a few minutes depending on the device.
- **HA-Pocket itself:** the app announces a new version when you open it, and as the update entry
  **“HA-Pocket App”** in Home Assistant. Android always requires one tap on the device to install.
- **Marketplace extensions** are updated in Home Assistant as usual.

## 9. Troubleshooting

| Problem | What helps |
|---|---|
| “Oberfläche” is greyed out | Home Assistant is still starting. The button unlocks when it is ready. |
| The app stops after a while | Check battery setting and autostart (step 3). |
| ESP not detected on USB | Try another cable (some only charge), allow USB access, phone without OTG? |
| No “ESP über Bluetooth verbunden” in the log | Bluetooth on? “Nearby devices” permission granted? ESP powered? |
| Zigbee reacts slowly | Check the channel (see above), move the ESP closer to the devices. |
| App update says “Signatur passt nicht zur installierten App” (signature mismatch) | Affects Android 12 and older with a version before 0.1.112. Install the new APK by hand once (as in step 1, [download](../../../releases/tag/aktuell)) – settings and Home Assistant are kept. After that, updates from the app work again. |
| Zigbee is stuck | In Home Assistant, press **“Restart Zigbee2MQTT”** on the device “HA-Pocket”. |
| I want to report a bug | In the app, tap **“Diagnose teilen”** above the log and paste the text into a [bug report](../../../issues/new/choose). |
| Log shows `Permission denied … /proc/net` | Harmless – Android does not allow this without root. |

**Reporting bugs:** please open an [issue](../../../issues) with device, Android version and the
last lines of the app's log (button “Protokoll”; the text can be selected).

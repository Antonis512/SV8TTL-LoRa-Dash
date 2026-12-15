<p align="center"><img src="artwork/launcher-icon-preview.png" width="96" alt="SV8TTL LoRa Dash icon"></p>

# SV8TTL LoRa Dash

**An Android app for MeshCore and Meshtastic LoRa mesh radios.** Connect several radios at the same time (both families mixed) over Bluetooth LE, USB serial or TCP/Wi-Fi, and use them from one screen for off-grid chat, maps, position sharing, team coordination and emergency messages. No internet, computer or official radio app is needed once a radio is set up.

Built for field teams, search and rescue, emergency communications (EMCOMM), hikers and ham radio operators who run LoRa mesh networks. The interface is in **English and Greek**.

> **Status: beta.** The latest installable build is **0.10.56**. The map sharing, Tactical screen, ATAK and MECP features below are in the source on `main` and arrive with the next release. Checks on real phones and radios are listed in [PHONE-TESTS.md](PHONE-TESTS.md).

<p align="center">
  <img src="docs/manual/chat.png" width="200" alt="Chat screen">
  <img src="docs/manual/nodes.png" width="200" alt="Nodes screen">
  <img src="docs/manual/member-chat-en.png" width="200" alt="Untrained Member Mode chat">
</p>

## Why use it

- **Many radios at once.** MeshCore (MC) and Meshtastic (MT) radios can be connected together and you switch between them in Chat. The app sets no fixed limit on the number of radios.
- **Works off-grid.** Messages, positions and offline maps work without mobile data or internet.
- **Simple mode for new users.** Untrained Member Mode gives a single Chat screen with prepared contacts and channels.
- **Team map.** Share marks, shapes and geofences over LoRa, and see team members on a map-centred Tactical screen with MGRS coordinates.
- **Works with ATAK.** Marks and positions are exchanged with ATAK through Meshtastic's TAK support.
- **Emergency messages.** Send and read [MECP](https://github.com/mecp-org/MECP) (Mesh Emergency Communication Protocol) coded messages, shown in your own language.

## Features

- **Chat:** channel and direct messages, replies, search, message templates, phone position sharing and delivery information. Two viewing slots let you switch between connected radios. Long messages are split within radio limits and can be sent to several destinations at once.
- **Persistent sends:** retry a message every two minutes or more until it is confirmed, expires, is cancelled or reaches a retry limit. Repeat phone location sharing after 100 m of movement.
- **Contacts:** an address book for people, with photos, callsigns, notes and the MC and MT nodes each person uses. Import or link Android contacts, share contacts by QR code, and filter by group.
- **Nodes and signal:** search and filter heard nodes, see reception details, manage favourites, request node info, position, telemetry and route checks, and read MeshCore repeater status. Signal Quality shows zero-hop RF reports.
- **Map:** node positions and movement trails, offline maps, marks, overlays, circles, rectangles and geofence alerts that name the radio that heard the node. Filter the map by channel or contact.
- **Sharing over LoRa:** send marks with map symbols for friendly, hostile and neutral units (such as medical, vehicle, drone, boat, police, fire, wildfire and smoke), overlays and geofences on private channels or direct messages. The sender can later update or delete them, and receivers can keep a copy on their phone.
- **Tactical mode (optional):** a full-screen map with team list, distance and bearing, MGRS grid reference, measuring tool, night red mode and landscape or tablet layout. Received ATAK-type data is always shown, even when Tactical mode is off.
- **ATAK compatibility:** receive marks from ATAK and send marks to ATAK through Meshtastic (TAK/CoT, port 257). MeshCore users of this app share the same kinds of marks with each other.
- **MECP emergency codes:** compose MECP messages from the chat box in every mode, read them as cards in the chat, and see positions on the map. All 21 MECP languages are included and can be updated from the MECP releases.
- **Untrained Member Mode:** a simple Chat screen for less experienced users, with MECP available too.
- **Radio settings:** read and change a connected radio's Wi-Fi and Bluetooth settings, save and restore LoRa profiles, copy one radio's settings to another, and transfer nodes and contacts.
- **Notifications:** sounds per contact, node or channel, and silencing.
- **Backups:** export conversations, export or merge full app backups, and save channel settings.
- **Housekeeping:** nodes not heard for 30 days are removed from the app and the radio. Favourites, your own radios and nodes linked to a contact are kept.
- **Updates in the app:** Config → Check for Updates downloads new builds from this repository.

## Install

1. On an Android 8.0 or newer phone, download [SV8TTL-LoRa-Dash-debug.apk](https://github.com/Antonis512/SV8TTL-LoRa-Dash/raw/main/updates/SV8TTL-LoRa-Dash-debug.apk).
2. Open it and allow installing from this source when Android asks.
3. Open the app, go to **Config → Add Radio Connections**, and choose Bluetooth, USB or TCP / Wi-Fi under MeshCore or Meshtastic.

The APK is a beta build signed with a debug key. Later versions install over it through **Config → Check for Updates**.

### Connections

- **Bluetooth LE** and **USB serial** work with standard MeshCore companion and Meshtastic radios.
- **TCP / Wi-Fi:** enter the host or IP address and port. Meshtastic uses port **4403**. MeshCore offers **5000** as a starting value and needs a TCP companion endpoint or serial bridge. TCP is not encrypted, so use a trusted network or VPN.
- **Radio Wi-Fi / Bluetooth** (Config) switches a radio between Wi-Fi and Bluetooth where the hardware supports it. MeshCore needs companion protocol 14 or newer. A change can reboot the radio, so reconnect and read the settings again to check.

## Documentation

- [English user manual](USER-MANUAL.md) · [Ελληνικό εγχειρίδιο](USER-MANUAL-el.md)
- [Map sharing and Tactical mode guide (PDF, English and Greek)](docs/guides/SV8TTL-LoRa-Dash-map-sharing-guide.pdf)
- [MECP emergency messages guide (PDF, English and Greek)](docs/guides/SV8TTL-LoRa-Dash-MECP-guide.pdf)
- [Build notes and development history](docs/notes/)

## Credits and licence

SV8TTL LoRa Dash is an independent Android adaptation based on OverMesh Lite. It is not an official OverMesh, MeshCore, Meshtastic or ATAK product. The code is under the [MIT licence](LICENSE). Third-party notices are in [src/main/assets/licenses](src/main/assets/licenses/) and in the app under **Config → About**, and the provenance record is in [LICENSING.md](LICENSING.md). MECP language packs are by the MECP contributors (CC BY 4.0).

## Build

The app is a Java Android project with its interface as web pages in a WebView (`src/main/assets`). Build the debug APK with `gradlew assembleDebug` (`gradlew.bat` on Windows). The release steps are in [updates/README.md](updates/README.md).

## Tests

One command runs the Java smoke tests, the browser tests and the Python tests:

```
npm install
pip install -r tests/requirements.txt
npm test
```

It needs a JDK 21+ (`java`/`javac` on PATH, or `JAVA_HOME`; Android Studio's bundled `jbr` works), Node 22+ and Python 3. The browser tests use installed Google Chrome on Windows, `CHROME_PATH` if set, or else Playwright's Chromium (`npx playwright install chromium`). The first run downloads two jars for the Java tests from Maven Central into `build/test-deps`. Run one group with `npm test -- java` (or `browser`, `python`), or only some tests with `npm test -- ui-smoke RetryProtocol`.

Tests listed in `tests/known-failures.txt` still run but do not fail the run. Tests that need a phone, an emulator or a map pack are skipped and listed in `tests/run-all.cjs`.

GitHub Actions (`.github/workflows/ci.yml`) builds the debug APK and runs `npm test` on every push and pull request. The APK it builds is signed with the runner's own debug key, so it is for checking only; releases still come from the local build.

## Project notes

Build notes, feature notes and the development history are in [docs/notes](docs/notes/). Start with [PROJECT-HISTORY.md](docs/notes/PROJECT-HISTORY.md) and the older [TODO.md](docs/notes/TODO.md). Physical phone checks are listed in [PHONE-TESTS.md](PHONE-TESTS.md).

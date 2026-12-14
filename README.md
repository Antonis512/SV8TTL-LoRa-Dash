# SV8TTL LoRa Dash

**Beta 0.10.56** adds countdowns and reply details for Meshtastic Req info and Req position, separate request timeouts, and a remembered choice for Bluetooth activation. [Build notes](docs/notes/BUILD-0.10.56.md).

**Config → Radio Wi-Fi / Bluetooth** reads and changes the selected connected radio's network settings without the official app. Meshtastic supports switching between Wi-Fi and Bluetooth where the hardware supports them. MeshCore requires local CLI protocol 14 or newer and firmware exposing Wi-Fi settings; Bluetooth availability is determined by its firmware build. Connect first using a working BLE, USB or TCP connection. Changes can disconnect/reboot the radio; reconnect and read the settings to verify. Physical switching tests remain pending.

SV8TTL LoRa Dash is a standalone Android app for using MeshCore and Meshtastic nodes through Bluetooth, USB serial, or optional TCP/Wi-Fi. It supports simultaneous connections and works without requiring a Windows computer or TCP radio connection.

For TCP, open **Add Radio Connections → TCP / Wi-Fi** under the correct radio family and enter the host/IP and port. Meshtastic defaults to port **4403**; MeshCore offers **5000** as an editable starting value and requires a compatible TCP companion endpoint or serial bridge. Use the actual port configured on the endpoint. Saved nodes reconnect using their last saved connection address. TCP uses an unencrypted stream; use a trusted network or VPN. Physical MC/MT TCP testing remains pending.

- **Chat:** exchange channel and direct messages, reply, search saved conversations, use message templates, share phone positions, and view delivery information. Two viewing slots let you switch between connected nodes.
- **Persistent sends:** retry a message at intervals of at least two minutes until confirmation, expiry, cancellation or an optional retry limit. Repeat phone-location sharing after movement of at least 100 metres and the configured interval.
- **Contacts:** keep profiles, photos, callsigns, notes and node assignments; import or link Android contacts; filter contacts with a group dropdown.
- **Nodes and signal:** search and filter discovered nodes, inspect reception details, manage favorites, and request supported information or route checks. Signal Quality shows confirmed zero-hop RF reports.
- **Map:** display node positions and shared-location trails with arrows from older to newer reports. Use offline maps, saved marks, overlays and geofences. Received map history has a rolling 30-day retention period.
- **Member mode:** provide a simpler Chat screen with prepared contacts and channels for less experienced users.
- **Sending controls:** split long messages within supported limits, send to selected destinations, and pause or continue sending chains.
- **Notifications:** configure sounds and silence alerts globally, by contact or by node.
- **Records and backups:** keep notes and templates, export conversations, and export or merge app backups.
- **LoRa profiles:** save current MT or MC settings on the phone and restore them to the same radio after experimenting. Read-back checks verify restored settings; channels and keys are separate.
- **Language:** select English or Greek in Config. Names, message contents and technical identifiers remain unchanged; unmapped interface text falls back to English.

Detailed instructions: [English manual](USER-MANUAL.md) · [Ελληνικό εγχειρίδιο](USER-MANUAL-el.md).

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

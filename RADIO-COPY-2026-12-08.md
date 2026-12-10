# Radio copy and contact transfer — local 0.10.51 (78)

0.10.50 was published on GitHub main as commit `0c1c2e6c7e924726848b18e80d4c13b33873be62`, with matching APK and update manifest. The notes describe Android compatibility without identifying a phone model. The subsequent feature preview was published with contact sharing/import and Chat scrolling in Beta 0.10.53 on 10 December 2026; see BUILD-0.10.53.md.

## Available operations

- **Copy Radio:** read a connected source or use a saved snapshot, choose a same-family destination, select categories and optionally contacts, review the overwrite warning, reread the destination and save its backup before writing.
- **Transfer nodes / contacts:** select missing contact identities; existing IDs and radio configuration are preserved by the application's write plan. Device identity and identity keys are never copied. Meshtastic firmware itself may favorite imports or evict older database entries when full; the preview explains this and verification checks retained contacts.
- **Verify last copy:** reread the destination and compare the expected settings, imported identities and retained contacts. Pending verification survives restart/disconnection. Acknowledgment alone is never reported as verified.
- **Manage saved radio backups:** delete selected source snapshots or destination backups. Nothing is silently pruned. Snapshots are private to the app's no-backup directory, with a 100-snapshot limit and bounded parsing. They are not exported with conversation backups or Android cloud backup.

Both radios need not be connected simultaneously. Read the source, cancel destination selection, connect the destination and choose the saved source. A saved destination backup can be selected to restore compatible categories to the original device. Contact restore remains additive and does not delete extra contacts. This is not a firmware image or identity-key backup.

## Capability limits and exclusions

| Category | Meshtastic | MeshCore |
|---|---|---|
| Channels and channel keys | Reported slots, roles and channel options | Reported slots, names and keys; clear excess destination slots |
| LoRa | Portable radio fields; preserve calibration and hardware controls | Frequency, bandwidth, spreading factor, coding rate, power, client repeat |
| Device behaviour | Role, rebroadcast behaviour, node-info interval, selected power-saving fields | Manual contact policy, telemetry modes, advert location policy, multi-ACK setting |
| Position | Reporting/GPS behaviour; preserve pins and fixed mode unless coordinates explicitly selected | Location policy through device behaviour |
| Fixed coordinates | Explicit selection, enables fixed mode | Explicit selection |
| Wi-Fi | Enable state, SSID and password; preserve IP/Ethernet | Local CLI 14+ and all credential reads must succeed; reboot then verify |
| MQTT | Supported MQTT configuration | Not offered |
| Nodes/contacts | `add_contact`, firmware acceptance and subsequent node database read-back required | Add/update command used only for missing full public keys; capacity checked |

Hardware-dependent categories require matching reported hardware and firmware; channels and contacts can move between different compatible hardware of the same family. Only categories successfully read from both radios appear. Unsupported response errors do not become invented settings.

Excluded: owner/device identity, device identity keys, device name, firmware, pairing records, hardware pins, calibration, static IP addresses and Ethernet configuration. The wire plan never issues owner/private-key writes. Imported contacts do not carry RF measurements, heard times, learned routes or manually verified trust status. The UI labels their provenance; imported loading snapshots do not advance last-heard evidence.

Operations run on the Android main thread through the existing BLE/USB/TCP sessions. The affected session's normal command polling and periodic send dispatch are paused during the transfer. Connection-generation changes, timeouts, command rejection and write failure stop the operation without replaying writes. Backups and expected results are flushed before the first write. There is no claim of automatic rollback across firmware reboots; use the retained backup and read-back verification.

## Validation

`RadioCopySmoke` passes 186 assertions covering MT/MC snapshots and writes, identity/security exclusions, channel replacement, destination field preservation, capability/family gates, contact merging and route stripping, retained-contact checks, private snapshot persistence, Wi-Fi copying, reply correlation, rejected commands and timeout without replay. Browser tests check both Config controls and portrait/landscape fit. Native instrumentation with simulated radios passed on Android 11/API 30 in both three-button and gesture navigation: category/contact selection, overwrite warning, durable backups, writes, preservation of identity/existing contacts, verified read-back and dialog bounds. An initial emulator System UI hang was recovered with a cold boot; the final runs passed. The general UI smoke, TCP transport, connectivity admin and loading regression suites also passed.

Physical BLE/USB/TCP copying on MC and MT remains pending. Earlier physical connection/reconnect, simultaneous radios, initial nodes/channels and Chat selection, Contacts scrolling and navigation/cutout/keyboard checks remain pending until reported by the user.

Protocol references consulted: official Meshtastic `admin.proto`, `config.proto`, `module_config.proto`, `mesh.proto`, firmware `AdminModule.cpp` and `NodeDB.cpp`; MeshCore `companion-v1.18.0/examples/companion_radio/MyMesh.cpp`. Implementation and tests are locally authored. Existing MIT attribution, application ID and signing configuration are preserved.

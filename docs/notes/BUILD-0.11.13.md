# SV8TTL LoRa Dash Beta 0.11.13 (97)

29 December 2026

@ mentions in Chat, Reply with MECP, a steadier Meshtastic connection, and node histories for one or all of your radios (pull requests 80 to 82 and 84 to 87).

## Chat

- **@ mentions**: typing **@** in Channels, DM or Untrained Member Mode opens a list of nodes above the message box. Meshtastic sends `@!nodeid`, the format the official apps use; MeshCore sends `@[Name]` and also lists people heard in the channel. Received mentions show the node's name, and tapping one opens the node's actions. A long message is never split inside a mention.
- **Reply with MECP**: tapping a received MECP message now offers **Reply with MECP** under **Reply**. It opens the MECP window on the Response codes and sends the answer to the same channel or person (on a Meshtastic channel as a reply to that message).

## MECP

- An MECP message with extra spaces between codes, for example `MECP/0/M01  37.98,23.72 trapped`, now gets its map pin and is copied to ATAK, following the MECP 1.6.0 rule.

## Meshtastic connection

- The app now tells a connected Meshtastic radio every 30 seconds that the phone is still there, as the official app does, over Bluetooth, Wi-Fi and USB. Some radios ended an idle connection: ESP32 radios with power saving or set as a router turned Bluetooth off, and firmware 2.7.21 or newer closes an idle Wi-Fi connection after 15 minutes. The signal stays between phone and radio and uses no LoRa airtime.
- This does not help with drops caused by a weak Bluetooth signal, range or a radio restart, and there is still no automatic reconnection.

## Node histories

- **Signal report**, **Statistics**, **MT Ping** and **Traceroute history**, opened from a node, have a **My radio** list: one of your radios or **All my radios**. With all radios, each record names its radio and the graphs draw one line per radio. **Clear ping log** now asks for confirmation.
- The saved **MT Ping** log can be opened while the radio is disconnected, or for a node only saved on the phone. **Ping now** needs the radio connected.

## Request timeouts

- New defaults in **Config → Request timeouts**: 15 seconds for MT Ping, 45 seconds for the others (was 60). MT Ping and MC Ping now have separate fields. Values you set yourself are kept.

Greek is included, and the user manuals (EN + GR) are updated. The APK was built, signed and checked on GitHub (Release workflow), and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.12. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

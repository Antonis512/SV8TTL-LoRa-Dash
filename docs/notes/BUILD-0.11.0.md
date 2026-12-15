# SV8TTL LoRa Dash Beta 0.11.0 (84)

15 December 2026

The biggest update so far: everything merged on GitHub since 0.10.56 (pull requests 2 to 42).

## Map sharing over LoRa

- **Marks, overlays and geofences** can be sent over MeshCore and Meshtastic radios as text messages, to private channels and contacts only. Lines, areas, **rectangles and circles**, with colour and line style.
- Shared items can be **updated, deleted for everyone, or set to expire** (Remove after). Receivers can keep a shared item on their phone with **Keep on this phone**.
- **Symbol pins** with friendly / hostile / neutral / unknown frames and types (infantry, medical, drone, boat, police, **fire, wildfire, smoke** and more), drawn with milsymbol. Labels can be folded. Long MeshCore marks are sent in up to 5 parts.
- **Map filters** by channel, several contacts and nodes, like groups and channels.
- Nodes not heard for 30 days leave the Map and Nodes, and are also removed from the radio's own list.

## Tactical mode and the Tactical screen

- **Config → Tactical mode**: switch for symbols and ATAK exchange, mute channels, delete received map data. It is off after first install; after that your choice is kept through updates.
- **Tactical screen**: full-screen map with a status strip, MGRS coordinates bar and action dock; **Team** list (nearest first), **target card**, long-press to mark, **ruler** for distance and bearing, chat as a half-sheet over the map, **night colours**, landscape rail and side sheets on tablets.

## ATAK

- Positions and chat from ATAK users on Meshtastic are shown (compatible with ATAK, CoT on Meshtastic port 257).
- With Tactical mode on, marks sent over Meshtastic also reach ATAK, long ones in parts; long ATAK marks are received.

## MECP emergency messages

- Write and read **MECP** coded messages. In Chat they appear as cards in your language with an MECP window; they also show on the map, go to ATAK, and work in Untrained Member Mode.
- **Config → MECP language**: show MECP codes in any of the 21 MECP languages, or the same as the app.
- The MECP code texts update themselves from the MECP project about once a week when the phone has internet (checked by SHA-256).

## Other changes and fixes

- **Bluetooth off**: the prompt now offers Yes, YES and do not ask again, No, NO and do not ask again. Change the remembered choice in **Config → Add Radio Connections → When Bluetooth is off**. Users who pressed the old one-way "Do not ask me again" are asked once more. Refusing Bluetooth no longer stops queued USB and TCP/Wi-Fi radios.
- **Radios stay connected when the phone rotates** (also dark mode, split screen and language changes).
- Fixed a crash at every start after restoring certain full backups.
- Each chat keeps its newest **500 messages** in memory, so long sessions on busy channels stay fast. Older messages stay saved; **Load older** still reads them.
- Map popups name your receiving radio; geofence alerts name the radio that heard the node.
- MeshCore repeater status numbers are shown; reactions whose original message is missing are shown.
- Greek Chat: two Adv buttons beside A− A+; buttons readable on small phones. 24-hour time everywhere in Contacts.
- Packet safety net, hidden geofences remembered, clearer update error, lighter updates.
- Greek translations are included for all new screens.

New user guides (PDF, English and Greek): [map sharing, ATAK and Tactical](../guides/SV8TTL-LoRa-Dash-map-sharing-guide.pdf) and [MECP](../guides/SV8TTL-LoRa-Dash-MECP-guide.pdf).

The debug APK build and the automated Java, browser and Python tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.10.56. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

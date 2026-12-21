# SV8TTL LoRa Dash Beta 0.11.8 (92)

21 December 2026

MT Ping and a message time fix (pull requests 64 and 65).

## MT Ping

- New **MT Ping** button in the menu of a Meshtastic node (Nodes, or the contact linked to it). It checks that the node can be reached without showing anything on the other radio or in the other person's app.
- **Ping now** sends one tiny packet. Only a confirmation from that node counts as a reply; a relay being heard does not. A reply shows the time it took and the hops, and for a direct reply also SNR and RSSI.
- **Schedule a ping** at a chosen date and time, from 1 minute to 30 days ahead, up to 10 per node. It is sent only while the app runs and the same radio is connected; otherwise the log shows Skipped or Missed.
- The **Ping log** keeps the newest 50 pings per node, and the node's details show the **Last ping**.
- The Ping timeout in **Config → Request timeouts** also applies to MT Ping.

## Verified delivery (Meshtastic firmware 2.8.1 or newer)

- When both radios run firmware 2.8.1 or newer, the recipient's radio signs its confirmation. DM ticks then read **Delivered to recipient · verified**, and pings show **verified**. A confirmation that claims to come from the recipient but fails the signature check is not counted.

## Message times

- A received message is never dated after the moment the phone got it. Before, a sender or radio clock a few minutes ahead could place an incoming message below your own reply.

Greek translations are included, and the user manuals (EN + GR) describe MT Ping. The debug APK build and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.7. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

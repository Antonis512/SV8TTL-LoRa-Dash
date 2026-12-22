# SV8TTL LoRa Dash Beta 0.11.9 (93)

22 December 2026

Copy nodes between your radios, the radio's time on waiting Meshtastic messages, and a button fix (pull requests 66 to 68).

## Copy to my radios

- A node that only one of your radios has heard could not be messaged from your other radios. Each node (in **Nodes**, and under a person in **Contacts**) now has **Copy to my radios**.
- The window lists your radios of the same network. Connected radios get the node at once; the others get it when they next connect (you can cancel this).
- The app now remembers the public details (name, type, public key) that radios report, so the radio that heard the node does not need to be connected. A key heard only over the air never replaces a key already known.
- Meshtastic needs firmware 2.6.8 or newer; older firmware is refused with a message. The firmware stars added nodes. MeshCore keeps an existing contact's route and star, and reports a full contact list.

## Message times

- Meshtastic messages that waited on the radio while the phone was away now show the time the radio received them, not the time you connected. Messages already saved with the connection time cannot be corrected.

## Config → My Nodes

- **Connect Selected** no longer looks greyed out when a disconnected radio is ticked. Connect Selected, Disconnect Selected and Disconnect All dim only when they are unavailable.

Greek translations are included, and the user manuals (EN + GR) describe Copy to my radios. The APK was built, signed and checked on GitHub (Release workflow), and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.8. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

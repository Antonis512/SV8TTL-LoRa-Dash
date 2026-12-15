# SV8TTL LoRa Dash Beta 0.11.2 (86)

15 December 2026

Map filters, mark chat lines and a sound fix (pull requests 47 to 50).

## Map and Tactical screen

- The **Channels** filter now lists every channel of the connected radios (MeshCore and Meshtastic) plus Direct messages, not only channels that had carried a map item.
- Filters are renamed to say what they decide: **Team members – Groups**, **Team members – Contacts**, **Map items – Channels** (Greek too), on the Map and in the Tactical Team panel.
- On the Tactical screen, nodes of the people in the Team list get a **blue ring**.

## Marks

- A mark you sent with **Remove after** stays on your map after that time, dimmed, and says "Expired for recipients on …". Receivers' copies are removed as before.
- Meshtastic marks now add a **📍 chat line** (name · note · coordinates, View on map) in the channel or DM, with the delivery tick for the sender. Receivers see the same line and get a "📍 Mark" notification. MeshCore mark lines also start with 📍.

## Sound

- Message and geofence sounds keep playing when you lock the phone while the app is open.

The map-sharing guide (EN + GR) is updated. The debug APK build and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.1. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

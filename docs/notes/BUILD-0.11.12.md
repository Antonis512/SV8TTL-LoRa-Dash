# SV8TTL LoRa Dash Beta 0.11.12 (96)

26 December 2026

SNR and RSSI graphs in Traceroute history, and a fix for node statistics requests (pull requests 76 to 78).

## Traceroute history

- Two new graphs beside Hops and Round trip, on the same time axis:
  - **SNR** with two lines: **We heard them** (the reply at your radio) and **They heard us** (your request at the other node). Works for Meshtastic traceroutes already saved.
  - **RSSI**, **We heard them** only, because the other node does not send its RSSI back. It is saved for traceroutes sent from this version on.
- With relays in between, these are the signals of the last relay before each end; the window explains this, and each record names the relay ("through …").
- The result window and each saved record show the reply as heard by your radio: SNR · RSSI.
- MeshCore: RSSI comes from the radio's reception log when the logged packet matches. A path discovery does not report how they heard us.

## Node statistics

- **Request node statistics** no longer says "connect the MT radio and reload this contact first" while the radio is connected. The request now goes out for any node saved on the phone for that radio, also when the radio no longer lists it.
- Each remaining refusal has its own message: radio not connected, radio still loading, or node neither listed nor saved.
- The Statistics and Signal Quality windows show the node's saved name instead of only its id.

Greek is included, and the user manuals (EN + GR) describe the new graphs. The APK was built, signed and checked on GitHub (Release workflow), and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.11. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

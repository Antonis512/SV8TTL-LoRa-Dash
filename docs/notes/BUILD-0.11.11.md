# SV8TTL LoRa Dash Beta 0.11.11 (95)

24 December 2026

Traceroute history with graphs, and node settings no longer "Unknown" (pull requests 73 and 74).

## Traceroute history

- Every Meshtastic traceroute and MeshCore path discovery you send is now saved on the phone, answered or not, also after the radio disconnects (newest 1,000 per radio and node).
- New **Traceroute history** window with two graphs: hops out and back over time, and round-trip seconds. Tap a graph to read the nearest traceroute and open its route with the SNR of each hop.
- Filter by node (or all nodes) and period, or choose dates. **Delete … traceroutes** removes exactly what is selected, after a confirmation; single traceroutes can be deleted too.
- Open it from a node's menu, from a finished traceroute, or from **Config → Radios → Traceroute history**.
- Forgetting a node or deleting a radio also deletes its traceroutes. They are not included in App Backup.
- Trace notes and route headings in the traceroute result window are now in Greek too.

## Node settings

- Nodes no longer show **Settings: Unknown** in Map, Nodes and Contacts. A node gets the LoRa settings your radio had when it heard the node, also for nodes from the radio's own list and messages that waited on the radio. Nodes heard before a preset change keep the old preset.
- Nodes already saved as unknown are filled in when the app starts.
- Nodes that arrived over the internet show **Settings: via MQTT**.

Greek is included, and the user manuals (EN + GR) describe Traceroute history and node settings. The APK was built, signed and checked on GitHub (Release workflow), and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.10. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

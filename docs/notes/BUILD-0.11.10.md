# SV8TTL LoRa Dash Beta 0.11.10 (94)

23 December 2026

Contact names in Chat (pull request 71).

## Chat

- Received messages now show the name of the contact a node is linked to, beside the sender's name and in the same orange as in Nodes, for example `PASIXERA 18SV1536 B · Διονύσης`. This covers channels, DMs, message search in Chat and the message menu title, for Meshtastic and MeshCore.
- If a node has both a linked contact and a name set with **Enter Name**, Chat shows the contact name. With only an Enter Name, nothing changes.
- Your own messages keep your radio's name as before.
- Contacts load when the app starts, so names appear without opening Nodes or Contacts first.
- On MeshCore channels the message carries only the sender's name, so the contact name appears only when that name matches a single known node linked to a contact.

Greek is included, and the user manuals (EN + GR) describe the contact names in Chat. The APK was built, signed and checked on GitHub (Release workflow), and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.9. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

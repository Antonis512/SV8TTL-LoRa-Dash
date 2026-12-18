# SV8TTL LoRa Dash Beta 0.11.5 (89)

18 December 2026

MeshCore room servers and Meshtastic Store & Forward (pull requests 56 and 57).

## MeshCore room servers

- Room servers have a **Log in** button in Nodes. Enter the room password, and optionally tick **Remember password on this phone** and **Log in automatically when this radio connects**.
- After logging in, the app shows your access: Admin, Read and write, or Read only. A wrong password may still give read-only access if the room allows it. Logging in also brings the posts you missed.
- Each room post shows the name of the person who wrote it.
- **Req status** on a room server opens a **Room server status** window with the room's own figures, such as posts received and delivered.
- Room passwords stay on this phone and are not included in backup files.

## Meshtastic Store & Forward

- Replies from a Meshtastic Store & Forward server now appear. Messages it replays land in their channel or DM with the original sender and time. History summaries, statistics and other server replies show as a direct message from the server.

Greek translations are included. The debug APK build and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.4. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

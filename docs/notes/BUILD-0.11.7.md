# SV8TTL LoRa Dash Beta 0.11.7 (91)

21 December 2026

Store & Forward replays are marked (pull request 63).

- A message replayed by a Meshtastic Store & Forward server shows **Via S&F** (Greek: **Μέσω S&F**) before its hop count in the bubble's grey line. It still arrives at the end of its channel or DM as unread, and a replay of a message already in the chat is still skipped.
- The debug log (**Config → Export debug log**) gets one line for each replay: sender, chat, and whether it was shown or already in the chat. Message text is not logged. This lets you compare a server's count with what arrived.
- The mark is kept in backups.

The debug APK build and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.6. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

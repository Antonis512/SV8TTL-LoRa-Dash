# SV8TTL LoRa Dash Beta 0.11.6 (90)

21 December 2026

New-message indicators in Chat, and fixes for message order, delivery ticks and hop limit (pull requests 58 to 62).

## Chat: what is new

- Messages that arrive while the end of a chat is on screen count as read, so unread badges no longer come back later for messages you already saw.
- The unread line says what is new, for example "2 new messages · 1 reaction", and new messages have an accent edge.
- A **↓ N new messages** button appears when messages arrive while you are reading further up.
- Reactions to your own messages light the badge and notify like a message; tapping the alert jumps to the message and the reaction glows green for 2 seconds.
- A long tap on a reaction lists who reacted with what.

## Message order and times

- Meshtastic messages without a radio time (often Store & Forward replays) no longer read "Time unavailable" or sort before all history. A reply never sorts before the message it answers, and a repeated replay is not saved twice.
- When a radio's or sender's clock is clearly wrong, messages use the phone's time, so they no longer land months back in history. Applies to Meshtastic and MeshCore. Messages already saved with such times are repaired once.
- The app sends the phone's time to a connected Meshtastic radio after it loads, so radios without GPS have a clock after a restart.

## Delivery ticks and reach

- A Meshtastic DM's delivery confirmation that arrives after the app reconnected or restarted is now kept. Only a confirmation from the recipient itself counts.
- A MeshCore DM's confirmation that arrives right after a short Bluetooth drop is now kept.
- Meshtastic packets are sent with the radio's own hop limit (up to 7) instead of always 3, so DMs reach nodes further away.

## Nodes

- **Add to Favorites** and ignore work for Meshtastic nodes first heard after connecting, without waiting for a reconnect.

Greek translations are included. The debug APK build and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.5. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

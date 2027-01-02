# SV8TTL LoRa Dash Beta 0.11.15 (99)

2 January 2027

Copy Radio in the background, radios that get a new number after Meshtastic 2.8, and a USB fix (pull requests 93 and 94).

## A radio that comes back with a new number

- Updating Meshtastic from 2.7 to 2.8 gives a radio a new node number, and the app refused the saved radio with "Radio identity differs from the saved device". Now a Meshtastic radio at the same saved address connects, and the app asks **Same radio, new number?**
- **Move them** brings chats, history, map data, settings, waiting jobs and linked contacts to the new number. It also works when the radio is already saved twice; messages saved under both numbers are kept once.
- **Move them cannot be undone. Make an App backup first** (Config → App backup).
- **Not now** asks again at the next connection. **Different radio** keeps them apart and stops asking.
- A radio used only by USB has no address to recognise it by, so connect it once by Bluetooth to be asked.

## Copy Radio in the background

- While a radio is read or written, a window shows a bar, a percentage and the current step (read, write, check). **Continue in background** or Back closes it, and the copy goes on, also with the screen off. Opening **Copy Radio** shows the window again, and the app's notification shows the percentage.
- The result or the next question opens by itself; if the app is not on screen, a notification tells you.
- While a radio is being copied to, messages, reactions, adverts, requests, map marks and settings for it are refused with the reason, and a typed message stays in its box. Persistent messages and **Send to multiple** wait for it, and a scheduled MT Ping is logged as skipped. Your other radios work as usual.
- Disconnecting that radio, **Disconnect All** and closing the app ask first. Swiping the app away from recent apps still stops the copy without asking.
- The app asks Android for one more permission, to keep the phone awake only during a copy. Android shows no prompt for it.

## Copy Radio and Transfer nodes / contacts

- **Shortened names:** Meshtastic 2.8 cuts long names to 25 bytes (about 12 Greek letters). Such nodes no longer cause "Copy not verified" when everything else, including the key, matches. For any other difference the app names the node and what differs.
- **Only favorites** lists just the source's favorites, already ticked. Backups saved by 0.11.13 or older do not record favorites, and the app says so.
- If no radio is ready, or the chosen one is busy, a window says why, goes on by itself, and has **Cancel**. MeshCore radios no longer look busy because of routes kept from received messages.

## USB

- The app now sends the "ready" signal (DTR and RTS) that nRF52 radios wait for before they send anything.

Greek is included, and the user manuals (EN + GR) are updated. The APK was built, signed and checked on GitHub (Release workflow), and the automated tests (GitHub Actions) passed. These changes have not yet been tried on a real phone or radio. The APK uses the same application ID and signing certificate as 0.11.14. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

# SV8TTL LoRa Dash Beta 0.11.1 (85)

15 December 2026

Tactical screen polish and two small fixes (pull requests 43 to 46).

## Tactical screen

- The clock is gone from the top strip (the phone already shows the time).
- The normal map's zoom buttons no longer peek out behind the top strip.
- **Hold to copy coordinates**: hold a finger on the lat/lon or the MGRS part of the coordinate bar to copy it.
- **Delete on the target card**: a mark you sent offers Delete for everyone or Delete only here; other marks are deleted from this phone after OK.
- **Send result under Send**: Send mark and Send shape now show Sending…, sent, queued, or why not (in red). A short MeshCore mark reports "Mark sent to the MeshCore radio".
- **Full-screen chat**: Messages and MECP open over the whole screen with a title bar; × (or Back) returns to the map.
- **Team filters**: the Team panel has Filters (Groups, Channels, Contacts), shared with the normal Map.

## Other

- MECP: the People field is now called **Number of people affected (Pax)**.
- Map: Clear filters and Search nodes line up with the filter boxes.
- Greek translations included. The map-sharing guide (EN + GR) is updated.

The debug APK build and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.0. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

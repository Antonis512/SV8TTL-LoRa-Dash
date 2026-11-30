# SV8TTL LoRa Dash Beta 0.10.41 (68)

30 November 2026 — publication requested by the user.

- Every retained shared-position report now has an exact-coordinate dot and a sender name/sequence tag, such as Stellina · 3/7. Previously only the newest report had a marker.
- Tap any report for its timestamp, coordinates, sender ID, receiving radio and channel. The latest report has a bold tag.
- Sender colours remain consistent across updates and apply to markers, trails and direction arrows. Names and IDs distinguish senders even where colours repeat.
- Regression coverage includes all seven coordinates supplied in the latest screenshots, six connecting segments, and simultaneous independent sender tracks. Fit visible includes the southern outlying report. The screenshots do not establish loss from phone storage.

Validation: map-tracks.cjs passed, including sender/receiver/channel separation and retention; assembleDebug passed. Physical MC/MT reception and phone layout checks remain pending. The earlier Android inset test was blocked by the emulator's old WebView lacking the existing replaceChildren API.

Package: org.overmesh.android. Version: 0.10.41 (68). Existing signing certificate retained and verified: 5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0.

Independent Android adaptation based on OverMesh Lite, not an official OverMesh release. MIT attribution and existing notices are preserved. Production signing and replacement licensing remain undecided.

APK size: 10596848 bytes. SHA-256: d9990e4064e66b67d1004a8f5be2e7eeebe6c1312835b22d72682da03183560c.

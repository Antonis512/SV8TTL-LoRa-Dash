# SV8TTL LoRa Dash Beta 0.10.44 (71)

2 December 2026 — APK build and GitHub update requested by the user.

- Map name tags appear only for the selected shared route. Tap empty map space to clear selection.
- Gaps longer than 30 minutes separate shared routes for selection and deletion.
- Earlier point popups offer Break route, splitting after that report. The latest point offers Start new route from next report. Neither action deletes reports or changes another phone's map.
- Manual boundaries persist in the phone database and map backup; deleting a section keeps adjacent sections, including reports sharing a timestamp. Existing 30-day map retention applies.
- Config → Connect known nodes opens My nodes and starts the existing Connect All Available procedure.
- Greek Sending options now translates Send to Multiple as Μαζική αποστολή; new route actions include Greek labels.

Validation: assembleDebug passed. Map track, real MapLibre interaction, route split and language tests passed during implementation; SQLite persistence and equal-time deletion checks passed. Package/version and APK signature verified. Physical MC/MT connections, route controls, Contacts scrolling and gesture/three-button Android insets remain pending.

Package: org.overmesh.android. Signing certificate matches 0.10.43: 5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0.

APK size: 10615101 bytes. SHA-256: 4141d1f92a2b2b6a2e17b9150e851462f890be68a8090e2dd8689ce8b5c948b9.

Independent Android adaptation based on OverMesh Lite, not an official OverMesh release. Existing MIT attribution, provenance and notices are preserved. Production signing and replacement licensing remain undecided.

# SV8TTL LoRa Dash Beta 0.10.40 (67)

30 November 2026 — source, APK and GitHub release publication requested by the user.

- Shared position reports now form one trail per sender, receiving radio and channel even when waypoint IDs change. This also joins already saved reports, fixing the missing segment shown in the Stellina screenshots.
- Finished, expired and stopped persistent jobs have a Delete button. Active jobs must be stopped before deletion.
- Persistent location is now labelled Persistent position.
- Added regression coverage confirming the original expiry deadline stays fixed across retries, restart and resume. Expiry renewal was not reproduced; this is verification of existing scheduler behavior.

Validation: assembleDebug passed; browser map/persistent UI tests passed; 64 scheduler assertions passed on Android API 30. The emulator inset test was blocked by its old WebView lacking the existing replaceChildren API. Physical MC/MT behavior, reconnect/initial loading, simultaneous connections, Contacts scrolling and gesture/three-button/keyboard insets remain pending.

Package: org.overmesh.android. Version: 0.10.40 (67). Existing signing certificate verified against the previous published APK: 5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0.

Independent Android adaptation based on OverMesh Lite, not an official OverMesh release. Existing MIT attribution and notices remain unchanged. Production signing and replacement licensing remain undecided.

APK size: 10596332 bytes. SHA-256: b140685e3379d1b3225dc11c13c6e5e7654f105a5133455e8bc75bd6ee079bd0.

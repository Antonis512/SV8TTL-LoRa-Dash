# SV8TTL LoRa Dash Beta 0.10.49 (76)

6 December 2026 — APK build and GitHub update requested by the user.

Corrected Meshtastic network protobuf mappings: SSID uses field 3, password field 4 and Ethernet enable field 6. The prior mapping could write the password into SSID and leave the actual password unchanged. Reading SSID, retaining the password, selecting an open network and preserving unrelated network settings now follow the official schema. Affected radios need their correct credentials entered again.

Undated MT/MC signal reports can still use a marked phone receipt time in signal history, but that fallback no longer advances Nodes last heard. Historical MT node/packet times and MC advert/message times remain intact. Existing inflated saved times are not automatically repaired. MC saved advert/message timestamps are sender times, and live timestamp-free advert notifications use phone arrival time as an approximation; they do not establish an exact receiver-side history.

Validation: gradlew.bat assembleDebug passed. ConnectivityAdminSmoke and HeardTimestampSmoke passed against the compiled app classes. APK package/version and signing certificate verified. Physical MT/MC configuration, reconnect, Contacts scrolling and Android inset checks remain pending.

Package: org.overmesh.android. Signing certificate matches 0.10.48: 5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0.

APK size: 10636633 bytes. SHA-256: 42c068be42c4a95f6d8aeecd6939041781c7bc084e36120aa599965fa6e63ca3.

Independent Android adaptation based on OverMesh Lite, not an official OverMesh release. Existing MIT attribution, provenance and notices are preserved. Production signing and replacement licensing remain undecided.

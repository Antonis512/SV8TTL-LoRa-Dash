# SV8TTL LoRa Dash Beta 0.10.51 (78) — local preview

8 December 2026. Copy Radio and Transfer nodes/contacts were implemented following the agreed scope. GitHub updater files remain at the separately published 0.10.50.

Copy Radio offers successfully read compatible categories, replaces selected channels/keys, preserves device identity/identity keys/name, and saves a destination backup before writing. Transfer adds selected missing contacts; existing IDs are skipped. Expected results survive disconnects for Verify last copy. See RADIO-COPY-2026-12-08.md and the English/Greek manuals for capability gates, firmware contact-database behaviour, backup limits and recovery.

Validation: gradlew.bat assembleDebug and assembleDebugAndroidTest passed. RadioCopySmoke passed 186 checks. Native instrumentation with simulated radios passed on Android 11/API 30 with both three-button and gesture navigation, including the overwrite preview, backup, writes, contact merge, identity preservation, read-back and dialog insets. Browser copy-control and general UI smoke tests passed in portrait/landscape. ConnectivityAdminSmoke, LoadingProtocolSmoke and TcpRadioSmoke passed. Final rebuild after the compatibility-details dialog fix passed; that small dialog return-path change was not rerun through instrumentation.

Physical MC/MT BLE/USB/TCP copying and earlier device checks remain pending. A successful build, simulated radio or emulator test does not establish physical radio compatibility.

Package: org.overmesh.android. Existing debug signing configuration retained; certificate SHA-256: 5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0.

APK size: 11082108 bytes. SHA-256: e23dc6d130234382fa0303d3f6e8461481af3d43be7fef76c3a47932d4c20079.

Independent Android adaptation based on OverMesh Lite. Existing MIT attribution, provenance and notices preserved. No new firmware or third-party implementation was copied. This feature preview has not been published to GitHub.

# SV8TTL LoRa Dash Beta 0.10.52 (79) — local preview

Built 9 December 2026. Nodes now has Import node aligned right beside Sort. Per-node Share provides a contact QR code, copyable/shareable official-format link, and MeshCore zero-hop advert sharing. Import supports offline camera QR scanning and pasted links, compatible destination selection, preview, duplicate prevention, private backup, add-contact writes and read-back verification. Existing JSON/history backup import remains separate. English/Greek UI and manuals updated. Includes the pending Copy Radio / Transfer nodes features from 0.10.51.

Validation:
- `gradlew.bat assembleDebug` and `assembleDebugAndroidTest` passed.
- NodeContactSmoke: 147 checks passed, including MT/MC link parsing, public-key retention, removal of trust/MAC data, malformed input, legacy MeshCore advert parsing, duplicate prevention, actual add-contact writes/read-back, selected-key zero-hop commands and responses.
- RadioCopySmoke: 186 checks passed.
- Browser UI smoke and radio-copy controls passed. Contact button routing and right alignment passed at 320, 360, 390 and 780 pixel widths in English and Greek.
- Native Android 11/API 30 simulated-radio tests passed in both three-button and gesture navigation: copy regression, import/cancel/duplicate/wrong-family handling, preserved channels/identity, public-contact read-back, rendered QR decoding, clipboard, pasted links, scanner launch and inset checks.
- The emulator initially restarted its Android system during boot and recovered. An initial native test selected an empty dialog icon instead of the QR image; the test selector was corrected and both navigation runs subsequently passed. A browser assertion was corrected to count its specific bridge call instead of assuming it was the last call among periodic background updates.
- APK signature verified, matching the existing update certificate: `5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0`.

APK: `SV8TTL-LoRa-Dash-debug.apk`, 11,476,546 bytes.
SHA-256: `c2b4cde3742a01ff610575a51a5afc520b9283ecfc53c202c6247ffb56d8e0ae`.

Physical camera scanning, official-app QR interoperability, MT/MC contact import and zero-hop reception still need device tests. Successful import asks for reconnect to refresh Nodes; unsuccessful verification retains the private backup and pending record. Existing MC/MT Bluetooth connection/reconnect/simultaneous-radio, Contacts scrolling and physical inset checks remain pending. No phone was installed or modified during this work. GitHub and `updates/latest.json` remain at published 0.10.50; this APK has not been published.

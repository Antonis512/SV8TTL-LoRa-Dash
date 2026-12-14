# SV8TTL LoRa Dash Beta 0.10.53 (80)

10 December 2026. Publication authorized for source, debug APK and updater manifest.

Includes Copy Radio, Transfer nodes / contacts, private destination backups and read-back verification; node contact QR/link sharing and import, offline camera scanning, MeshCore zero-hop advert sharing; and automatic Chat scrolling for newly sent channel and direct messages. English/Greek controls and manuals are included. See RADIO-COPY-2026-12-08.md and NODE-CONTACTS-2026-12-09.md for supported operations and limits.

Validation for this publication:

- `gradlew.bat assembleDebug` passed.
- RadioCopySmoke: 186 checks passed; NodeContactSmoke: 147 checks passed.
- Radio-copy browser controls passed in portrait/landscape. Contact import placement and routing passed at 320/360/390/780 pixels in English and Greek. Channel/direct outgoing-message scrolling and incoming-message reading-position checks passed.
- The broader `chat-actions.cjs` suite stops at an existing contact-menu expectation (`No matching contact`); it is not reported as passing. Focused scrolling tests passed independently.
- APK package/version verified: `org.overmesh.android`, code 80, name 0.10.53. Signature verified and matches the previously published APK: certificate SHA-256 `5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0`.
- OverMesh MIT and ZXing license/notice assets verified inside the APK.
- Earlier simulated-radio/native checks in both Android navigation modes are recorded in BUILD-0.10.51.md and BUILD-0.10.52.md; those device tests were not rerun for this publication.

Published APK: `updates/SV8TTL-LoRa-Dash-debug.apk`, 11,063,351 bytes.
SHA-256: `77b071ff6266d21c32dfcd8b7f517587603f286ac21d9dac7201d4d7663494a9`.

Physical MC/MT copying/import, camera scanning, official-app QR interoperability and zero-hop reception remain pending. Earlier Bluetooth connection/reconnect/simultaneous-radio, Contacts scrolling and navigation/cutout/keyboard checks remain pending. No phone was installed or modified during publication.

Independent Android adaptation based on OverMesh Lite. Existing attribution, dependency notices, application ID and debug signing configuration are preserved. Production signing and replacement licensing remain undecided.

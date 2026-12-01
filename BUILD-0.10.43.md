# SV8TTL LoRa Dash Beta 0.10.43 (70)

1 December 2026 — APK build and GitHub update requested by the user.

- Saved Messages resolves stored sender IDs to the selected radio's saved contact names, including offline history and the sender filter. Unknown senders retain their IDs.
- Config → Data & app → Save / Load Settings provides named, phone-stored LoRa profiles bound to their source radio. Save reads current settings from the connected radio. Load confirms the profile and verifies the result by read-back. Check saved settings is read-only.
- MT retains the complete LoRa configuration. MC retains frequency, bandwidth, spreading factor, coding rate, signed transmit power and client repeat. Channels and keys are excluded.
- Interrupted or partial writes remain unconfirmed. Reconnect after an MT reboot or timeout and use Check saved settings. English and Greek UI guidance and manuals updated.

Validation: assembleDebug passed. LoRa save/load/check protocol tests, radio-settings parser checks, channel-admin and favorite regressions, profile browser tests and settings-window tests passed. JavaScript syntax checks passed. Physical MT/MC restore/reconnect, simultaneous radios, Contacts scrolling and Android gesture/three-button inset checks remain pending.

Package: org.overmesh.android. Version: 0.10.43 (70). Signing certificate matches 0.10.42: 5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0.

APK size: 10612845 bytes. SHA-256: 074b508568a8438acd4516edfe901ab2a87411fc358b68b9a89b3d6292b8834c.

Independent Android adaptation based on OverMesh Lite, not an official OverMesh release. Existing MIT attribution, provenance and notices are preserved. Production signing and replacement licensing remain undecided.

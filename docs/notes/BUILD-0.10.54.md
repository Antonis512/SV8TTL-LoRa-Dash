# SV8TTL LoRa Dash Beta 0.10.54 (81)

11 December 2026. Source, debug APK and updater manifest publication authorized.

Meshtastic node details place Statistics to the right of Signal report. The Signal Quality request is labelled Request signal report. Statistics has its own request, date filters, expandable reports and clear-history confirmation. Direct, relayed, unknown-hop and MQTT statistics are displayed with route labels. Both request paths share received statistics; direct RSSI/SNR graphs remain restricted to confirmed zero-hop radio receptions. Clearing one kind of history preserves the other. English and Greek UI labels are included.

Validation:

- `gradlew.bat assembleDebug` passed for version 0.10.54 (81).
- `tests/signal-history.cjs` passed: direct graph filtering, non-direct statistics, shared refresh, date filters, separate clear actions, offline behavior, responsive windows and side-by-side node buttons.
- `tests/language.cjs` passed: Greek/English round trip and narrow layouts.
- `compileDebugAndroidTestJavaWithJavac` passed. Database preservation assertions were added but not executed on a device.
- APK package/version verified: org.overmesh.android, code 81, name 0.10.54.
- APK signature verified and matches the previously published APK: certificate SHA-256 `5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0`.
- Bundled license/notice assets retained; no dependency or signing changes.

Published APK: `updates/SV8TTL-LoRa-Dash-debug.apk`, 11,065,151 bytes.
SHA-256: `753b4614b3cc9ec76b9cbbe59f390661f66366b773a8dae36ab8e5296324e4d7`.

Physical direct/relayed statistics requests and gesture/three-button navigation, cutout and keyboard checks remain pending. Earlier MC/MT Bluetooth connect/reconnect/simultaneous-radio and Contacts scrolling checks also remain pending. No phone was installed or modified during publication.

Independent Android adaptation based on OverMesh Lite. Attribution, application ID and existing signing configuration preserved. Replacement licensing and production signing remain undecided.

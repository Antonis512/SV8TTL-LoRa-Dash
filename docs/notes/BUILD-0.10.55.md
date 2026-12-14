# SV8TTL LoRa Dash Beta 0.10.55 (82)

12 December 2026. APK build and GitHub publication authorized, superseding the earlier source-only instruction.

Includes:

- My Nodes updates remembered radio names from fresh identity reports received through another radio. Older/equal/unknown-age reports cannot replace an established name; transport address and last-connected time are preserved. Database version 25 adds name freshness metadata.
- Connecting remains visible through transport setup and node/channel synchronization; Connected appears when synchronization finishes.
- TR, Signal report and Statistics show remaining request time. Ping and Path Discovery share the countdown display. History refresh and date filtering retain the remaining native timeout.
- New Node Seen displays name plus node ID. Late names silently update an active notification without restoring a dismissed alert or changing its tap destination.
- Greek countdown text is included. Geofence overlap behavior and Req info/Req position protocol commands are unchanged.

Validation completed before publication:

- Java compilation and focused tests passed: known-radio-name.cjs, request-status.cjs, new-node-notification.py, signal-history.cjs, loading-ui.cjs and language.cjs.
- The broader traceroute-allowance.cjs suite fails at its existing MeshCore TR-button expectation (line 22). The same failure was reproduced using the previously published source assets; this suite is not reported as passing.

Physical radio, notification appearance and Android gesture/three-button navigation, cutout and keyboard checks remain pending. Earlier MC/MT Bluetooth connect/reconnect/simultaneous-radio and Contacts scrolling checks remain pending. No phone installation was performed for publication.

Independent Android adaptation based on OverMesh Lite. Existing attribution, dependency notices, application ID and signing configuration are preserved. Replacement licensing and production signing remain undecided.

Publication artifact verification:

- `gradlew.bat assembleDebug` passed.
- APK package/version: `org.overmesh.android`, code 82, name 0.10.55.
- Signature verified and matches the previous published APK: certificate SHA-256 `5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0`.
- OverMesh MIT and ZXing notices verified inside the APK.
- Published APK: `updates/SV8TTL-LoRa-Dash-debug.apk`, 11,067,551 bytes.
- APK SHA-256: `0e2d90b35cce96e1c961ff7bb7fef3b5534b3b56d03f4dd6ec6167ed67491ee2`.

# Position trails and persistent jobs — 30 November 2026

The supplied Stellina screenshots show three received positions at 16:21, 16:24 and 16:26, but separate map popups count one and two reports. MT shared positions were grouped by waypoint ID, which can change between manual sends and persistent jobs. The map now groups retained samples by protocol, receiving radio, sender and channel. This joins existing stored samples too, without rewriting history. Item visibility, retention and the 30-minute gap limit still apply. Lines connect reported positions; they do not reconstruct an unreported walking route.

Finished, expired and stopped jobs now offer Delete. Native code rejects deletion of live jobs, persists deletion and retains the record if storage fails. The English control title and job label now say Persistent position; its existing Greek translation is preserved.

Expiry investigation: the scheduler writes the absolute expires value only on job creation. Retries update nextAt (the next check), not expires. No renewal was reproduced. Added deterministic tests for both messages and positions through multiple attempts, process reload, explicit resume and the original deadline. All preserve the deadline and stop before a send at expiry. A newly started job has its own deadline.

Validation: map-tracks.cjs and persistent.cjs passed; PersistentJobsSmoke passed 64 assertions on Android API 30; gradlew.bat assembleDebug passed. APK: SV8TTL-LoRa-Dash-debug.apk. The subsequent release request authorizes publication as 0.10.40 (67), with the existing application ID and signing configuration; see BUILD-0.10.40.md.

Physical validation remains pending: replay/receive position reports across manual and persistent sends, confirm the whole trail, verify fixed job expiry and deletion, and check MC/MT known-device reconnect, initial nodes/channels and Chat selection, simultaneous connections, Contacts scrolling and phone insets.

Android inset validation attempt: the API 30 emulator's old WebView fails on the existing Element.replaceChildren call before layout checks. Gesture/three-button and keyboard checks are therefore not claimed for this build. Browser viewport/keyboard-layout checks passed.

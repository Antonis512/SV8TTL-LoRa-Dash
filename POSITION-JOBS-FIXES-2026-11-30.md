# Position trails and persistent jobs — 30 November 2026

The supplied Stellina screenshots show three received positions at 16:21, 16:24 and 16:26, but separate map popups count one and two reports. MT shared positions were grouped by waypoint ID, which can change between manual sends and persistent jobs. The map now groups retained samples by protocol, receiving radio, sender and channel. This joins existing stored samples too, without rewriting history. Item visibility, retention and the 30-minute gap limit still apply. Lines connect reported positions; they do not reconstruct an unreported walking route.

Finished, expired and stopped jobs now offer Delete. Native code rejects deletion of live jobs, persists deletion and retains the record if storage fails. The English control title and job label now say Persistent position; its existing Greek translation is preserved.

Expiry investigation: the scheduler writes the absolute expires value only on job creation. Retries update nextAt (the next check), not expires. No renewal was reproduced. Added deterministic tests for both messages and positions through multiple attempts, process reload, explicit resume and the original deadline. All preserve the deadline and stop before a send at expiry. A newly started job has its own deadline.

Validation: map-tracks.cjs and persistent.cjs passed; PersistentJobsSmoke passed 64 assertions on Android API 30; gradlew.bat assembleDebug passed. APK: SV8TTL-LoRa-Dash-debug.apk. The subsequent release request authorizes publication as 0.10.40 (67), with the existing application ID and signing configuration; see BUILD-0.10.40.md.

Physical validation remains pending: replay/receive position reports across manual and persistent sends, confirm the whole trail, verify fixed job expiry and deletion, and check MC/MT known-device reconnect, initial nodes/channels and Chat selection, simultaneous connections, Contacts scrolling and phone insets.

Android inset validation attempt: the API 30 emulator's old WebView fails on the existing Element.replaceChildren call before layout checks. Gesture/three-button and keyboard checks are therefore not claimed for this build. Browser viewport/keyboard-layout checks passed.

## Follow-up: every report is identifiable

The 18:34 screenshots show seven distinct coordinates from Stellina. The previous renderer drew a marker only for the newest report, leaving earlier reports as unlabelled line vertices. Every retained shared-position report now has an exact-coordinate dot and a name/sequence tag (for example Stellina · 3/7), with timestamp, sender ID, receiver, channel and coordinates in its popup. The latest report is bold. Sender colours are stable across updates and used for both points and line arrows; names/IDs remain authoritative where colours repeat.

The seven supplied coordinates are covered by a browser regression: seven markers and six chronological segments. The southern report at 37.756236, 23.452688 is included; the screenshot alone cannot prove loss from phone storage, and the report may fall outside the shown viewport. Fit visible includes all retained filtered report coordinates. Routes connect received samples directly, including the reported out-and-back movement; they do not infer roads or intermediate locations. Multiple senders remain separate.

Validation: map-tracks.cjs passed, including two senders, receiver/channel separation, old-report retention and the seven-coordinate fixture. assembleDebug passed. The subsequent publication request authorizes release 0.10.41 (68) and its matching update feed; see BUILD-0.10.41.md. Physical checks remain pending.

# Route controls and node positions — 1 December 2026

- Fixed displaced shared-position dots: the app CSS overrode MapLibre's absolute marker positioning with relative positioning. Real MapLibre rendering tests now measure dot centres against projected route vertices at two zoom levels.
- Tap a shared route line or marker to highlight the route. Hold the selected line/marker for 650 ms to open its Delete/Cancel dialog. Moving more than 10 px cancels a hold. Deletion is local, scoped by protocol, receiver, sender, channel and selected report time range. Chat history remains; subsequent reports are not included in an already opened deletion request.
- Shared phone position reports now update the node's last-known position with explicit received/sent provenance and report time. Older reports cannot overwrite newer positions. Existing retained shared reports are promoted on database opening and backup merge. Deleting the route retains the independent last-known node point; it does not revert a newer GPS/native position.
- Successful transport writes of outgoing phone-position messages now save a sender-side trail. Failed writes do not. This records submission to the radio, not proof of mesh delivery; previously sent Chat history is not retroactively reconstructed.
- Own-node DM actions can choose another connected radio on the same protocol whose contact list contains the target. Chat switches to that sending radio and keeps the own node as the recipient. This does not attempt cross-protocol messaging or a radio-to-itself transmission.

Validation: map-tracks.cjs, own-node-dm.cjs and map-route-interaction.cjs passed. The latter uses actual MapLibre rendering and checks alignment, line selection/highlight, long press, cancellation and scoped deletion. assembleDebug and assembleDebugAndroidTest passed. Android storage regression results are recorded below.

Local build after published 0.10.41; no new publication requested. Existing application ID, signing configuration, MIT attribution and provenance remain unchanged. Physical MC/MT sends, reconnect/loading/Chat selection, simultaneous radios, Contacts scrolling and gesture/three-button/keyboard insets remain pending.

Android API 30 route-only instrumentation passed: latest-point retention, rejection of older reports, deletion isolation by receiver/sender/channel, preservation of subsequent reports, sent-position provenance, promotion of previously retained reports and protection of a newer native position. The complete legacy HistoryInstrumentation suite stopped earlier in its existing artificial v16 downgrade fixture because mt_usage already existed; no full-suite pass is claimed.

Subsequent user authorization: these changes are included in GitHub Beta release 0.10.42 (69) and its matching update feed. See BUILD-0.10.42.md.

# SV8TTL LoRa Dash Beta 0.10.42 (69)

1 December 2026 — GitHub publication requested by the user.

- Fixed shared-position dots displaced from route lines by incorrect marker CSS positioning.
- Tap a route to highlight it, then long-press for Delete/Cancel. Deletion removes the selected saved reports from this phone, preserving the node's latest known point, Chat history, other routes and reports newer than the selection.
- Received shared positions update the node's last-known position with timestamps and provenance. Old reports cannot overwrite newer positions; existing retained shared reports are promoted at startup and backup merge.
- Outgoing phone positions successfully written to the radio now create a sender-side trail. This indicates radio submission, not confirmed mesh delivery.
- DM actions for own nodes can select another compatible connected radio that knows the target as a contact. No cross-protocol or radio-to-itself messaging is attempted.
- Removed the current-radio-settings fallback for older MT receptions. Both MT and MC now attribute settings only within the confirmed settings interval. Unknown historical settings stay unknown; already stored incorrect labels cannot be reliably reconstructed automatically.

Validation: real MapLibre alignment/selection/long-press tests at phone width, map-track and own-node DM browser tests, Android API 30 route-storage checks and 8 reception-settings policy checks passed. assembleDebug passed. The full legacy database suite stopped in its existing artificial v16 downgrade fixture because mt_usage already existed; no full-suite pass is claimed. Physical MC/MT and Android inset checks remain pending.

Package: org.overmesh.android. Version: 0.10.42 (69). Existing signing certificate verified: 5f5f9e0071e32ff2702567aa27940645dadda37df9183b1ceb16b8e09d6041b0.

Independent Android adaptation based on OverMesh Lite, not an official OverMesh release. Existing MIT attribution, provenance and notices are preserved. Production signing and replacement licensing remain undecided.

APK size: 10600460 bytes. SHA-256: 8d08da6da9269c976629cbee003b58ce6e993f40196d7699a503ab78e9118cca.

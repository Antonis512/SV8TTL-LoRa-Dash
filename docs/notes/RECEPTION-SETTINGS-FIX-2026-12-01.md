# Reception settings correction — 1 December 2026

The user reported that hearing nodes on new custom settings assigned those settings to nodes last heard days earlier.

Two MT paths caused this: the node snapshot used the current session RF label when the reception record had no saved settings, and observedSettings skipped the settings-start timestamp check for MT. Removed the current-settings fallback for both live and saved-only node rows. Both MT and MC now attribute settings only within the current confirmed settings generation and time interval. Historical, undated and future packets remain unclassified unless they already have a saved observation.

This does not rewrite saved history or guess the original settings of an already misattributed record. Display-only fallback labels disappear with the fix; genuinely stored labels remain until supported by a new observation.

Also limited the pending shared-position promotion to app startup and backup merge. Lightweight MapData instances created during ordinary heard-event recording no longer reprocess all retained trails.

Validation: ReceptionSettingsSmoke passed 8 checks for days-old packets, settings boundaries, fresh receptions, reconnect generations, future times and unknown timestamps. gradlew.bat assembleDebug passed. Existing route and own-node DM changes remain included in the local APK. No release publication. Physical custom-settings reception checks remain pending.

Subsequent user authorization: these changes are included in GitHub Beta release 0.10.42 (69) and its matching update feed. See BUILD-0.10.42.md.

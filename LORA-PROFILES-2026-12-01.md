# Save / Load Settings — 1 December 2026

Publication update: the user subsequently authorized an APK build and GitHub update. Version 0.10.43 (70) was built successfully with the existing application ID and signing certificate. See BUILD-0.10.43.md. Earlier no-build statements below describe the initial implementation phase.

Config → Data & app → Save / Load Settings stores named LoRa profiles on this phone. Select a connected, fully loaded radio, enter a name and choose Save current settings. This performs a fresh read from the radio; it does not save the displayed RF label or an old connection cache. Up to 100 profiles are retained across app restarts, separately from messages.

After experimenting in the official app, disconnect that app and reconnect the same radio here. Select the radio, choose Load settings beside its profile, and review the confirmation. Profiles are bound to their source MT node ID or MC public key, and cannot be loaded onto another device or another protocol. Check saved settings performs a read-only comparison. Delete removes only the phone's profile.

MT stores the entire LoRaConfig protobuf, including unknown supported fields, preset/custom modulation, region, frequency slot and override, offset, transmit enable/power, hop limit, receive gain and the LoRa filtering flags. Load obtains a fresh admin session key, writes only LoRaConfig and requests read-back. Channels, PSKs, owner identity and other config sections are excluded. Because MT derives automatic frequency partly from the primary channel name, restoring LoRa alone cannot undo a separately changed primary channel name.

MC stores frequency, bandwidth, spreading factor, coding rate, signed transmit power and client-repeat mode. The repeat flag is read from device info because setting radio parameters would otherwise clear it. Device identity is checked from fresh self info. Parameter and power commands run sequentially, then both info reports are read again. Other MC tuning parameters, RX gain, path-hash mode and device settings are outside this profile.

Only a matching read-back produces the verified message. Errors, mismatches and timeouts do not imply rollback: a partial write may already have occurred. MT may reboot during a change; reconnect and use Check saved settings if the operation was interrupted. Timed-out MC operations quarantine late untagged responses until reconnect. Settings transactions block conflicting local admin operations and sends on that radio.

Profiles are local app preferences, not individual portable export files. Full App backup includes them through its existing preferences snapshot; its existing import rule restores that list only when the destination does not already have a saved profile list. Profile lists are not merged. Uninstalling or clearing app data removes local profiles. No APK, version increment, signing change or publication was requested or performed.

## Validation

- Standalone Java compilation of the changed protocol and Activity against the installed Android SDK and existing dependencies; no APK packaging.
- LoRaSettingsSmoke: MT request/source correlation, raw config preservation, passkey requirement, ACK/read-back sequence, scalar-default/field-order equivalence, mismatch, rejection; MC identity, repeat/power preservation, sequencing, read-only check, maximum power, malformed responses, timeout and late-response quarantine.
- Existing RadioSettingsSmoke regression checks.
- Browser UI test at 390px width: source-radio selection, save/load routing, disabled offline/busy controls, text escaping and overflow at two viewport heights. These do not replace physical Android inset checks.

Physical MT and MC Bluetooth save → change in official app → reconnect → restore → read-back checks remain pending, including MT reboot behavior, custom modulation, signed MC power, client repeat, simultaneous connected radios, app restart persistence and three-button/gesture navigation. Previously requested connection, Contacts scrolling and inset checks remain pending too.

## Protocol references

Original implementation using the existing local protocol infrastructure. No third-party implementation code or assets copied.

- https://github.com/meshtastic/protobufs/blob/master/meshtastic/admin.proto
- https://github.com/meshtastic/protobufs/blob/master/meshtastic/config.proto
- https://github.com/meshcore-dev/MeshCore/blob/main/examples/companion_radio/MyMesh.cpp

Existing MIT attribution, independent SV8TTL LoRa Dash Beta identity, application ID and signing configuration are preserved.

# SV8TTL LoRa Dash Beta 0.10.56 (83)

13 December 2026

- **Req info** shows a countdown, then the Meshtastic node’s long name, short name, role and hardware when reported.
- **Req position** shows a countdown, then coordinates, uncertainty radius and position time when available.
- Each window reports a timeout if no reply arrives. Configure the two timers independently under **Config → Request timeouts**. Both default to 60 seconds.
- When Bluetooth is off, **Do not ask me again** remembers the choice across app restarts. Turn Bluetooth on in Android settings to use a Bluetooth radio later.
- Greek translations are included.

The debug APK build, simulated radio reply tests and browser countdown tests passed. The APK uses the same application ID and signing certificate as 0.10.55. Physical radio replies and the Bluetooth prompt on a phone still need verification.

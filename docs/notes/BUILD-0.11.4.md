# SV8TTL LoRa Dash Beta 0.11.4 (88)

17 December 2026

Two fixes for connecting and for sounds (pull requests 54 and 55).

## Connect known nodes

- A radio that is switched off or out of range no longer stops the others: the app skips it and keeps connecting the rest.
- Saved Wi-Fi (TCP) radios are now tried too; an unreachable one is skipped like a Bluetooth radio that is not found.
- A radio still sending its data is not cut off at 70 seconds.

## Sounds

- Message and geofence sounds now play while the app runs in the background whenever their own sound switch is on (and notifications are not silenced). Before, they needed **Background message notifications** to be on.
- **Background message notifications** now controls only the pop-up previews. The help text is updated in English and Greek.

The debug APK build and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.3. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

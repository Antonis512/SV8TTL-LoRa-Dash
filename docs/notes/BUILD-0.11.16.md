# SV8TTL LoRa Dash Beta 0.11.16 (100)

2 January 2027

A fairer node check in Copy Radio's Verify last copy (pull request 96).

## Copy Radio and Transfer nodes / contacts

- With 0.11.15, **Verify last copy** could still say **Copy not verified** for a node because "Its name differs". A node sends its own name, role and model, and the radio takes them over whenever it hears the node, so they can change between the copy and the check. They no longer fail a copy.
- A copied node passes when its number and public key match. A missing node, one without details, or one with another key still fails, and the app says which.
- If the radio shows a different name, **Copy verified** lists the old and the new one. Names that Meshtastic 2.8 only shortened are not listed.
- Channels and settings are checked as strictly as before.

Greek is included, and the user manuals (EN + GR) are updated. The APK was built, signed and checked on GitHub (Release workflow), and the automated tests (GitHub Actions) passed. This change has not yet been tried on a real radio. The APK uses the same application ID and signing certificate as 0.11.15. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

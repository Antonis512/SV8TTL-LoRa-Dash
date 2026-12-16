# SV8TTL LoRa Dash Beta 0.11.3 (87)

16 December 2026

Tactical Tracks switch and firefighting symbols (pull requests 51 and 52).

## Tactical screen

- New **Tracks** button. When it is off, shared-location streams show only each person's latest point, without lines or older pins. The choice is remembered, like night colours.

## Marks

- A **Firefighting** group in the mark Type list, next to Fire, Wildfire and Smoke: Hot spot, Fire origin, Water point (Υδροληψία), Fire hydrant, Water tank, Water tanker (Υδροφόρα), Fire engine, Fire crew, Staging area, Evacuation point, Command post and Ambulance, with Greek names.
- Infantry and Armour move to the end of the Type list.
- Older app versions and ATAK still receive these marks: ATAK gets the plain frame with the type in the remarks, and the symbol comes back right when it returns.

The map-sharing guide (EN + GR) is updated with the new symbols. The debug APK build and the automated tests (GitHub Actions) passed. The APK uses the same application ID and signing certificate as 0.11.2. Checks on real phones and radios are listed in [PHONE-TESTS.md](../../PHONE-TESTS.md).

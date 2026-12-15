# Repository APK update files

`latest.json` and `SV8TTL-LoRa-Dash-debug.apk` are read by Config → Check for Updates. Keep them together on `main`.

For each update, increase `versionCode` and `versionName` in `build.gradle`, build with `gradlew.bat assembleDebug` using the same debug signing key, copy the resulting APK here, and record its exact byte length and SHA-256 in `latest.json`. Commit the source, APK and manifest together. Android rejects an update signed with a different key. Do not commit the signing key.

## Publishing from GitHub (no PC needed)

The **Release** workflow (Actions → Release → Run workflow) does the build and publish steps on GitHub. It signs with the key stored in the encrypted repository secret `RELEASE_KEYSTORE_BASE64`, stops if the APK's signer certificate is not the expected one (SHA-256 `5F:5F:9E:00 … 41:B0`), and then commits the APK and `latest.json` to `main`.

1. On `main`, raise `versionCode` and `versionName` in `build.gradle` and add `docs/notes/BUILD-<version>.md` (plus manual and guide version lines).
2. Run the workflow with that version. Leave **publish** unticked for a dry run (build and signer check only; the APK is attached to the run), tick it to publish.

This is a beta debug APK distribution. The production signing scheme and replacement license have not been chosen. Preserve the existing APK notices and the provenance record in `LICENSING.md`.

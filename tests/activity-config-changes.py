"""Rotating the phone, dark mode or split screen must not recreate MainActivity: that disconnects every radio."""
from pathlib import Path
import re

manifest = (Path(__file__).resolve().parents[1] / "src/main/AndroidManifest.xml").read_text(encoding="utf-8")
activity = re.search(r'<activity android:name="\.MainActivity"[^>]*>', manifest, re.S)
assert activity, "MainActivity declaration not found"
changes = re.search(r'android:configChanges="([^"]+)"', activity.group(0))
assert changes, "MainActivity has no android:configChanges, so rotation recreates it and disconnects radios"
handled = set(changes.group(1).split("|"))
needed = {"orientation", "screenSize", "screenLayout", "smallestScreenSize", "uiMode", "keyboardHidden", "locale"}
missing = needed - handled
assert not missing, f"MainActivity would still be recreated (and radios disconnected) on: {sorted(missing)}"
print(f"MainActivity keeps running through {len(handled)} kinds of configuration change")

"""Shared Chromium launch options for the Python browser tests.

Order: CHROME_PATH if set, then installed Google Chrome on Windows,
otherwise Playwright's own Chromium (python -m playwright install chromium).
"""
import os
import sys

WINDOWS_CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"


def chrome_options():
    if os.environ.get("CHROME_PATH"):
        return {"executable_path": os.environ["CHROME_PATH"]}
    if sys.platform == "win32" and os.path.exists(WINDOWS_CHROME):
        return {"executable_path": WINDOWS_CHROME}
    return {}

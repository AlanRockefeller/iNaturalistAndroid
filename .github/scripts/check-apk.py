"""Fail closed without displaying resource contents."""
import os
import re
import sys
import zipfile

expected = os.environ.get("GOOGLE_MAPS_ANDROID_API_KEY", "").encode()
found = False
with zipfile.ZipFile(sys.argv[1]) as apk:
    for entry in apk.infolist():
        data = apk.read(entry).replace(b"\0", b"")
        for key in re.findall(rb"AIza[A-Za-z0-9_-]{35}", data):
            if key != expected or entry.filename != "resources.arsc":
                sys.exit("Unexpected Google API key in APK")
            found = True
if expected and not found:
    sys.exit("Missing Android Maps key")

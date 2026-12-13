"""Check that the APK contains the exact web build and protocol fixtures."""

from pathlib import Path
import sys
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
web = root / "web" / "dist"
required = ["index.html", "notices.txt", "icon.svg", "openapi.json"]
for name in required:
    if not (web / name).is_file():
        sys.exit(f"Missing web build output {name}")

with ZipFile(sys.argv[1]) as apk:
    names = set(apk.namelist())
    if not {"AndroidManifest.xml", "classes.dex"} <= names:
        sys.exit("Expected an Android APK")
    for name in names:
        if name.lower().endswith((".jks", ".p12", ".keystore", ".pem", ".key",
                                  ".sqlite", ".sqlite3", ".db", ".log", ".env", ".map")):
            sys.exit(f"Unexpected APK entry {name}")
    for item in web.rglob("*"):
        if item.is_file():
            path = "assets/" + item.relative_to(web).as_posix()
            if apk.read(path) != item.read_bytes():
                sys.exit(f"Outdated APK asset {path}")
    for name in ("discovery.json", "extra.json"):
        if apk.read(name) != (root / "fixtures" / name).read_bytes():
            sys.exit(f"Outdated capture {name}")
    print("Dashboard, license notices and UPS captures verified.")

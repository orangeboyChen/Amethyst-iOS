"""Prepare the official Amethyst nightly for an arm64 simulator (Makefile PLATFORM=7)."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import subprocess
import plistlib
import sys

app = Path(sys.argv[1]).resolve()

def run(*args):
    subprocess.run(args, check=True)

def convert(path):
    with path.open("rb") as f:
        magic = f.read(4)
    if magic not in (b"\xcf\xfa\xed\xfe", b"\xca\xfe\xba\xbe"):
        return
    if magic == b"\xca\xfe\xba\xbe":
        if subprocess.run(["lipo", "-info", path], capture_output=True).returncode:
            return  # Java class files share this magic.
    run("xcrun", "vtool", "-arch", "arm64", "-set-build-version", "7", "14.0", "16.0",
        "-replace", "-output", path, path)
    if path.parent != app:
        run("codesign", "-f", "-s", "-", path)

files = [p for p in app.rglob("*") if p.is_file() and not p.is_symlink()]
with ThreadPoolExecutor(max_workers=6) as pool:
    list(pool.map(convert, files))
info = app / "Info.plist"
data = plistlib.loads(info.read_bytes())
data["CFBundleIdentifier"] = "dev.local.HomelabRuntime"
data["CFBundleDisplayName"] = "Homelab Minecraft"
data["CFBundleSupportedPlatforms"] = ["iPhoneSimulator"]
info.write_bytes(plistlib.dumps(data))
run("codesign", "--force", "--deep", "-s", "-", app)

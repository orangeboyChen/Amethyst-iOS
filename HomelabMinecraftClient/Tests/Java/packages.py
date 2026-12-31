"""Compare every indexed bootstrap library against the original directory walker."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

app = Path(sys.argv[1]).resolve()
jdk = Path(os.environ["JAVA_HOME"]) / "bin"
opts = [s.replace("@APP", str(app)) for s in json.loads((app / "launch.json").read_text())[0]]
def value(key):
    return next(s.split("=", 1)[1] for s in opts if s.startswith(key + "="))

modules = value("--module-path")
libraries = [s for s in value("-Djava.class.path").split(":")
             if s.startswith(str(app / "libraries")) and s not in modules.split(":") and "client-extra" not in s]
flags = [s for s in opts if s.startswith(("--add-", "-DlibraryDirectory="))]
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run([jdk / "javac", "--release", "21", "-proc:none", "-cp", modules, "-d", tmp,
                    Path(__file__).with_name("PackageCheck.java")], check=True)
    test = subprocess.run([jdk / "java", "-Dhomelab.tracePackages=true", "--module-path", modules, *flags,
                           "--add-opens=cpw.mods.bootstraplauncher/cpw.mods.bootstraplauncher=ALL-UNNAMED",
                           "-cp", tmp, "PackageCheck", *libraries], stderr=subprocess.PIPE, text=True)
    if test.returncode or not libraries or test.stderr.count("Indexed: ") != len(libraries):
        sys.exit(test.stderr)
    print("PASS indexed vs walked packages", test.stderr.splitlines()[-1])

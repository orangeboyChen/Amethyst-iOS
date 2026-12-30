"""Save a small simulator launch record without copying credentials or machine paths."""
from pathlib import Path
import re
import sys

docs = Path(sys.argv[1])
out = Path(__file__).resolve().parents[1] / "evidence"
out.mkdir(exist_ok=True)
patterns = re.compile(
    r'\[HOMELAB\] first cursor grab after |Reloading ResourceManager:|Sound engine started|'
    r'OpenGL Renderer:|Simple Voice Chat:|Simple Voice Chat 1\.21|Skipping initialization of Opus|'
    r'OpenAL initialized on device|Connecting to |Failed to connect|Connection lost|Client UDP channel|Closed UDP channel|'
    r'Failed to log in|Invalid session|Incompatible client|Disconnecting|mismatched mod|'
    r'Joined the game|Loaded [0-9]+ advancements|Server sent|Client connected|'
    r'Initializing .net/minecraft/client/(main/Main|multiplayer/ClientLevel|gui/screens/DisconnectedScreen)|'
    r'Initializing .de/maxhenkel/voicechat/VoicechatClient\x27|Initializing .*Rapier3D\x27|Loaded library .*_rapier'
)
with (out / "simulator.log").open("w") as target:
    for filename in ["game.log", "trace.log"]:
        if filename == "trace.log" and not (docs / filename).exists():
            continue
        with (docs / filename).open(errors="replace") as source:
            for line in source:
                if patterns.search(line) and "--accessToken" not in line:
                    target.write(re.sub(r"/Users/[^ ]+", "<local-path>", line))

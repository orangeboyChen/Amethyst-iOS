from pathlib import Path
import json, shutil, sys
src=Path.home()/"Library/Application Support/minecraft/assets"
dst=Path(sys.argv[1])
index=Path("indexes/17.json")
shutil.copyfile(src/index,dst/index)
for obj in json.loads((dst/index).read_text())["objects"].values():
    sha=obj["hash"]
    path=Path("objects")/sha[:2]/sha
    if not (dst/path).exists():
        (dst/path).parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(src/path,dst/path)

import os
import hashlib
import json
import sys
import shutil
from pathlib import Path
root=Path(sys.argv[1])
mc=Path.home()/'Library/Application Support/minecraft'
version='1.21.1-NeoForge-21.1.267'
game=mc/'versions'/version
neo=json.loads((game/(version+'.json')).read_text())
base=json.loads((mc/'versions/1.21.1/1.21.1.json').read_text())
def copy(src,dst):
    dst.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(src,dst)
cp=['@APP/bridge.jar','@APP/libs/lwjgl.jar','@APP/libs/launcher.jar','@APP/libs/jsr305.jar']
seen=set()
for lib in neo['libraries']+base['libraries']:
    path=lib['downloads']['artifact']['path']
    key=tuple(lib['name'].split(':')[:2])
    if key in seen or 'natives-' in path or key[0]=='org.lwjgl':continue
    if not (mc/'libraries'/path).exists():continue
    seen.add(key)
    copy(mc/'libraries'/path,root/'libraries'/path)
    cp.append('@APP/libraries/'+path)
for record in Path('Resources/mods.sha256').read_text().splitlines():
    digest, pattern = record.split('  ', 1)
    # A publisher may rename the physics mod. Always pin the actual JAR bytes.
    matches = [p for p in (game / 'mods').glob(pattern)
               if p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest() == digest]
    if len(matches) != 1:
        raise ValueError(f'Expected exactly one matching mod for {pattern}')
    mod = matches[0]
    copy(mod, root / 'mods' / mod.name)
jvm=['-DUIScreen.maximumFramesPerSecond=60','-Dglfw.windowSize=844x390','-Dorg.lwjgl.system.allocator=system','-Dorg.lwjgl.glfw.checkThread0=false','-Dorg.lwjgl.opengl.libname=libtinygl4angle.dylib','-Djava.class.path='+':'.join(cp),'-Djava.library.path=@APP/Frameworks','-Dorg.lwjgl.librarypath=@APP/Frameworks','-Dfml.earlyprogresswindow=false','-Duser.dir=@WORK','-Duser.home=@WORK','-Djava.io.tmpdir=@WORK']
# LWJGL recognizes the Darwin backend as Mac OS X. On OpenJDK Mobile,
# an unrecognized OS name can select WGL before GL capabilities are created.
jvm.append("-Dos.name=Mac OS X")
# LWJGL uses the legacy memory API on every vertex write. Zero cannot
# optimize away the JDK 27 per-access deprecation warning check.
jvm.append("--sun-misc-unsafe-memory-access=allow")
# Keep the symbol table from repeatedly resizing during the NeoForge class load.
# This Zero snapshot exposes the initial size as an experimental VM option.
jvm.extend(["-XX:+UnlockExperimentalVMOptions", "-XX:SymbolTableSize=1048576"])

if os.environ.get("HOMELAB_METAL_TERRAIN") == "1":
    jvm.append("-Dhomelab.metalTerrain=true")

if os.environ.get("HOMELAB_TRACE_CLASSES") == "1":
    jvm.append("-Xlog:class+init=info,library=info:file=@WORK/trace.log")
it=iter(neo['arguments']['jvm'])
for arg in it:
    if arg=='-p':arg='--module-path='+next(it)
    elif arg.startswith('--'):arg+='='+next(it)
    jvm.append(arg.replace('${library_directory}','@APP/libraries').replace('${classpath_separator}',':').replace('${version_name}',version))
args=neo['arguments']['game']+['--version',version,'--gameDir','@WORK','--assetsDir','@APP/assets' if (root/'assets').exists() else '@WORK/assets','--assetIndex','17','--versionType','release']
(root/'launch.json').write_text(json.dumps([jvm,neo['mainClass'].replace('.','/'),args]))
# NeoForge locates patched game jars by Maven coordinate outside the launch classpath.
for folder in ['net/minecraft/client/1.21.1-20240808.144430','net/neoforged/neoforge/21.1.267']:
    for file in (mc/'libraries'/folder).glob('*.jar'):
        copy(file,root/'libraries'/folder/file.name)

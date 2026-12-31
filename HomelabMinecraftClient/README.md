# Homelab Minecraft for iPhone

This experimental iPhone target embeds the Amethyst runtime and starts the Java edition client with NeoForge. It reuses the upstream native input and ANGLE bridges in ../Natives. All private game files are staged locally. The main launcher build is independent.

## Xcode

Open [HomelabMinecraftClient.xcodeproj](../HomelabMinecraftClient.xcodeproj) in the repository root. Select the shared **HomelabMinecraftClient** scheme. The target compiles the application sources in `HomelabMinecraftClient/Sources` and stages the matching native bridge, Java runtime, mods, Metal shaders and game assets. The bundle ID is `com.nowcent.homelab.minecraftclient`. Select your Apple development team in Signing & Capabilities for device builds. The new bundle ID has a separate sandbox and Keychain access group.

Before building, prepare the private inputs below and the full Zero inputs described in Simulator regression. For Xcode Run, place each platform's runtime contents under `build/runtime/iphoneos/` or `build/runtime/iphonesimulator/` relative to this directory. Each directory needs `Frameworks/`, `libs/` and `java_runtimes/java-21-openjdk/lib/security/cacerts`. Alternatively, pass the platform-specific app directory as the `AMETHYST_APP` build setting. Set `JAVA_HOME` as an Xcode build setting if the JDK is outside the Gradle toolchain cache.

The standalone app packages native dependencies as iOS frameworks. `Scripts/build-freetype.sh` compiles FreeType 2.15.0 with the selected Apple SDK and verifies the source archive against a pinned SHA-256 digest. For offline builds, place `freetype-2.15.0.tar.xz` in `build/deps/` before building. The first online build downloads the archive if needed. The runtime includes the FreeType Project License in `libfreetype.framework/FTL.txt`.

Portions of this software are copyright © 1996–2026 The FreeType Project (https://freetype.org/). All rights reserved.

Use Product → Archive for the Release configuration. The project keeps global JNI entry points in the archived executable. Run `bash Scripts/check-ipa.sh build/HomelabMinecraftClient-iphoneos.ipa com.nowcent.homelab.minecraftclient` after packaging. This local verification cannot establish TestFlight eligibility.

Device archives with `dwarf-with-dsym` include matching debug symbols for HomelabBridge, libtinygl4angle and FreeType. The runtime staging script checks their UUIDs and keeps the dSYMs outside the installed app. Prebuilt ANGLE, LWJGL and OpenAL libraries require matching dSYMs from their original builds.

The app declares the Games category and opts into Game Mode on supported systems. iOS controls actual activation. The client opens a playback-only audio session when starting the game. It mixes with other apps, supports silent mode and resumes after eligible interruptions. No microphone permission is required for game audio.

## Project layout

| Directory | Contents |
| --- | --- |
| `Sources/` | App lifecycle, account sign-in, input, rendering and runtime integration |
| `Resources/` | App metadata, icons and pinned mod checksums |
| `Java/` | JVM bridge and client performance mod |
| `Scripts/` | Xcode build phases, runtime staging, packaging and simulator scripts |
| `Tests/` | Input, rendering, Java, runtime and release checks |
| `fastlane/` | iPhone signing and TestFlight lanes |

## Build for an iPhone

Use an Apple Silicon Mac with Xcode, Python 3 and JAVA_HOME pointing at JDK 21. The tested runtime is the unmodified AngelAuraMC/Amethyst-iOS Actions artifact 12090496125. Unpack the ZIP and its IPA in a temporary directory. Do not run simulator.py on the phone runtime.

Install Minecraft Java Edition 1.21.1 and NeoForge 21.1.267 locally first. The scripts read libraries and asset index 17 from ~/Library/Application Support/minecraft. The NeoForge profile needs the JARs in Resources/mods.sha256 plus voicechat-neoforge-1.21.1-2.6.22.jar in its mods directory. The build stages game assets inside the private app for offline loading. Do not redistribute the resulting game bundle.

From this directory:

```sh
bash Scripts/build-iphone.sh /path/to/Payload/AngelAuraAmethyst.app
```

The output is build/HomelabMinecraftClient-iphoneos.ipa, an arm64 archive with an ad hoc signature. Use a compatible development profile to sign the executable and embedded libraries before installation. The deployment target is iOS 18.0 on iPhone. The simulator keeps its iOS 18.2 target to match the prebuilt simulator Zero VM. Device builds use the arm64 TinyFD library in `Natives/resources/Frameworks` because the nightly copy requires iOS 26.5. The IPA check verifies the app and framework metadata and each arm64 binary against the deployment target. The JVM currently uses interpreter mode and a 2 GiB heap ceiling. Simulator success does not verify iOS memory limits, executable memory availability, native library loading or physical device gameplay.

## Minecraft sign-in

Enter a server and select the [official Microsoft sign-in button](https://learn.microsoft.com/en-us/entra/identity-platform/howto-add-branding-in-apps). A new install has no preset server. Only addresses explicitly submitted on this device are saved.

The standalone target uses the same Minecraft public OAuth parameters and browser callback as Amethyst's account picker. The player signs into Microsoft in the system browser. The app validates state and uses PKCE, exchanges the session for Xbox, XSTS and Minecraft tokens, and checks the Java profile before launch. Refresh credentials stay in the device-only Keychain. Sign out from the gear after logging in. No application registration prompt or client secret is used.

## Launch progress

The iOS overlay follows seven startup stages. It displays specific tasks such as scanning dependencies, preparing Mixin, initializing a mod, registering content and baking models. The build adds a progress reporter to the staged FML loader. It samples one active mod every 200 ms while loading and logs changes with the `[LaunchTask]` prefix. Short tasks can finish between samples. The overlay uses known task descriptions and mod display names only. It does not show raw log messages. Elapsed time includes periods with no new progress events.

## Client performance

On OpenJDK Zero, the bundled client Mixin limits Minecraft 1.21.1's ambient block animation loop to 84 iterations on the first tick of a frame and 8 on extra catch-up ticks, down from 667. Local particles and ambient effects appear less frequently. Set `-Dhomelab.fullAmbientAnimations=true` in the launch JVM arguments to compare with the original behavior. HotSpot keeps the original budget. The server needs no changes.

Zero also batches the armor, heart, hunger and Inventory Profiles Next hotbar indicator sprites into ordered draws per atlas and reuses sky and fog samples for an unchanged position in the same world tick. Use `-Dhomelab.disableRenderCache=true` to compare the original rendering path. The launcher advertises the current screen's maximum refresh rate to GLFW. Minecraft's frame limit and VSync still apply.

The client keeps Create contraption meshes for ten seconds after the last access to avoid rebuilding them after slow frames. The original invalidation hooks still apply. For fixed-light Create meshes, the app compiles vertex transformation, diffuse shading and light packing into the native executable. Sodium submits a matching 32-byte block or 36-byte entity batch. The Zero runtime uses JDK 27’s `--sun-misc-unsafe-memory-access=allow` mode to avoid repeated deprecation checks on LWJGL vertex writes. Meshes with 16,384 to 65,536 vertices use four disjoint slices. Per-vertex world lighting, custom sprite shifts, shader packs and unsupported consumers retain the mod's renderer. Use `-Dhomelab.disableMeshBatch=true` to compare, or run `bash Tests/Java/mesh.sh` with JDK 21 to check both sizes.

For compatible Catnip draws, the client snapshots both the parent and local poses before the mod resets the buffer. The statically linked ARM64 code composes their model and normal matrices once per part in the existing submission. It preserves JOML's non-fused evaluation order. The CPU and Metal vertex paths consume the same resulting matrices. Perspective, fused arithmetic, disabled diffuse shading and shader packs retain Java composition. Set `-Dhomelab.disableNativePoses=true` to bypass this prepared path. Run `bash Tests/Java/Wheel.sh "$APP"` with JDK 21 for byte comparisons with the bundled JOML, including moving belt UVs, adjacent draws and rejected ranges.

The build specializes six JOML 1.10.5 matrix copy methods for exact Matrix3f and Matrix4f instances. Zero can copy the fields directly, including Matrix4f properties. Subclasses and custom source interfaces keep the virtual calls. The build checks the original class digests before editing the private JAR. Set `HOMELAB_MATRIX_COPIES=0` at build time to use the original methods.

For Create chain conveyors, a compatible chain part submits four crossed quads together. Endpoint light, pose, UV phase and mip selection are inputs to every submission. Cargo uses its normal renderer. Untrusted normals, shader packs and unsupported buffers use the original vertex calls. To compare, use `-Dhomelab.disableChainBatch=true` or run `bash Tests/Java/ChainMesh.sh "$APP"`.

Standard Create belt draws pass the current atlas origins and scroll offsets to the native geometry batch. Small immutable meshes with a standard fixed UV shift cache one remapped copy per buffer, up to 256 vertices. A new source or target sprite invalidates the copy. Factory panel segments also reuse the three centered rotations when starting at identity. Translation, color, light and overlay still come from each draw. The individual switches are `-Dhomelab.disableBeltBatch=true`, `-Dhomelab.disableStaticSpriteBatch=true` and `-Dhomelab.disableFactoryPath=true`.

Catnip fluid faces reuse the mod's original tile splits and UVs. The render thread keeps up to 16 small faces with weak references to their atlas sprites. Each draw supplies the current matrix, normal, light and tint. The native CPU and Metal paths both emit 32-byte block vertices. Shader packs, custom sprites and unsupported buffers retain the original draw. Use `-Dhomelab.disableFluidTiles=true` for comparison.

During a client block entity pass, adjacent pipe connections can reuse the last particle distance check when they share the same immutable block position, camera ID and eye position object. The first check calls Create's transformed distance method. Every connection still runs its flow, pressure and particle logic. Use `-Dhomelab.disablePipeRange=true` to disable reuse.

With native terrain enabled, the app reserves vertex ranges in draw order for standard glyphs, standard baked item lists, vanilla model cubes and compatible fixed-light Create meshes. It caches local cube geometry once per cube. Each draw still supplies its pose, texture region, tint, light and overlay. Java keeps text layout, model selection and per-face item color providers. Native code combines each tint with the source vertex channels, including alpha. For compatible double writers, such as enchanted items, Sodium still submits both layers from the transformed vertices. Run `bash Tests/Java/mesh.sh /path/to/sodium.jar` to compare the native colors with Sodium. At mesh completion the native bridge validates all ranges before writing. For meshes needed back on the CPU, batches of 8,192 or more vertices use four disjoint native slices. At 98,304 vertices the renderer tries Metal compute first. Smaller batches run serially. The simulator replay checks byte equality on 20k, 41k, 82k and 164k vertices across the serial and parallel CPU paths and the staged and shared Metal paths. Set `HOMELAB_PREFER_GPU_BATCHES=1` to lower the GPU threshold to 16,384 for device comparisons. Terrain stays on Metal independently of these thresholds. If Metal is unavailable the CPU handles the same layouts. Set `-Dhomelab.disableMetalGeometry=true` to disable these batches. Run `bash Tests/Rendering/geometry.sh /path/to/HomelabMinecraftClient.app` on a booted simulator to compare the CPU and Metal layouts.

For standard animal models, consecutive six-face cubes can share a parent transform. Native code expands each group in draw order, then applies the individual translations and rotations. Child hierarchies, custom parts and other unsupported geometry retain the original rendering calls. Use `-Dhomelab.disableAnimalGroups=true` to compare. Iris still selects the layer and records ordering. An open quad segment can reuse the builder in the current map while refreshing its last-use timestamp. Use `-Dhomelab.disableOpenSegments=true` to compare.

Metal compute batches can bind JNI inputs and the destination vertex range directly from shared buffers. Unaligned or untracked ranges use staging. Iris still needs the completed vertices before sorting and upload. On profiling runs, `[Geometry]` reports shared outputs, grouped animal parts and open segment hits.

For a standard 128 × 128 map texture, the client reads the current 256 palette entries and converts all 16,384 pixels in native code before the normal texture upload. Use `-Dhomelab.disableMapPixels=true` for the regular Java loop.

The stock item, cow, chicken, sheep and pig renderers read packed sky and block light from the native section table at the current probe position. Burning entities use block light 15. Custom renderers, shader packs, loaded sublevels and missing light layers retain the original lookup. Set `-Dhomelab.disableEntityLights=true` to compare. With `HOMELAB_PROFILE=1` the client checks one in 64 hits against the original renderer. The entity tests check that these five renderers still inherit the stock brightness getters.

The standard overworld light map uses one native 16 × 16 calculation per update. Brightness still comes from the transformed Java getter, including Exposure's offset. The live sky tint, world darkening, night vision, darkness, gamma and JOML rounding mode are inputs. Custom dimension effects, active shader packs and invalid inputs retain the original loop. Set `-Dhomelab.disableLightGrid=true` to compare. The bundled JOML uses a native double square root for normal positive inputs. Set `-Dhomelab.disableVectorRoots=true` for the original Java arithmetic. Run `bash Tests/Java/LightGrid.sh "$APP"` and `bash Tests/Java/VectorRoots.sh "$APP"` with JDK 21.

The chest path groups compatible closed lids, locks and bases after the renderer updates the angle and selects the light and material. Signs skip only the game's own empty sequences. Cached widths apply to plain literals and expire on font changes. Create outline selection checks a live section palette and packed cells before rejecting an empty neighborhood. Any possible hit goes through the original predicate. Run `bash Tests/Java/Chest.sh "$APP"`, `bash Tests/Java/Sign.sh "$APP"` and `bash Tests/Java/ModFast.sh "$APP"` to check these paths.

The cutout terrain pass reduces the current depth buffer to the furthest depth in each 8 × 8 pixel tile. Ordinary world-space chests, beds, banners and signs can skip rendering only when the matching depth data is complete and every covered tile is closer than the expanded object bounds. The render thread never waits for this check. The same check covers straight transparent pipe streams and factory panel connections of 2 to 64 steps. Each connection uses one expanded box covering the entire path. An anchor behind a wall alone cannot hide a visible segment. A camera mismatch, transformed pose or missing depth result preserves the draw. Set `-Dhomelab.disableMachineOcclusion=true` to disable these Create checks. Set `HOMELAB_DISABLE_OCCLUSION=1` to disable the depth check. Ordinary Create track turns can also skip rendering when both the game frustum and live clip matrix place the entire curve outside the view.

After 48 consecutive visible results, the block entity dispatcher skips 8 to 23 depth probes between tests. It draws untested objects normally. One hidden result restores full probing. Set `-Dhomelab.fullBlockQueries=true` to probe every eligible draw. Run `bash Tests/Java/collision.sh "$APP"` to verify probe spacing and recovery.

Compact Create mechanisms such as gears and gearboxes use the same depth test with a 1.25-block half extent. The client also tests belt segments with a 1.5-block half extent, idle frogports outside the crosshair and complete fluid tank bounds with a margin for boiler attachments. Belt controllers can render cargo along their entire line, so they always retain the normal draw. The visibility test rejects boxes entirely behind the eye or beyond a common screen edge. Boxes crossing the eye plane remain visible. Stationary empty and map frames can also skip a fully hidden draw after the original label callback. The client keeps up to four compatible wooden frame meshes by baked model identity. It submits current lighting, overlays, visible map contents and items on each draw. Set `-Dhomelab.disableFrameBatch=true` to bypass both frame optimizations.

Repeated Create motors and small bracketed drives can submit an existing native instance after the dispatcher checks visibility, block validity and distance. The first draw for each renderer and block state in every frame runs through Create. Subsequent draws still sample live lighting, rotation offsets, speed and animation time. Active sublevels, shader packs, Flywheel visualization, stress effects, debug coloring, damage overlays and two-part large gears keep the regular path. Set `-Dhomelab.disableMachineDispatch=true` to compare.

Repeated mechanical draws can look up a registered solid or cutout layer directly in the current Iris affinity map. Grouped draws, wrapping functions, missing entries and completed batches still go through the original ordering logic. The segment supplies a live builder on every draw. Set `-Dhomelab.disableIrisLayers=true` for comparisons.

The mechanical light probe samples the current light engine's visible section data before falling back to the game getter. Both dynamic emission and emissive rendering remain live. Set `-Dhomelab.disableDriveLight=true` to restore the game getter.

Consecutive Create instances with identical templates, axes, formats and state lengths share a command header. Every draw still reserves its own output range and supplies a separate pose, light and phase. Native code expands validated runs before CPU or Metal execution. An intervening vertex write starts a new run. Use `-Dhomelab.disableMachineRuns=true` to compare separate commands.

Adult animal models reuse their ordered parts and share local cube vertices within each open geometry batch. Bone poses, visibility, light, overlay and tint remain per draw. Mutable cube lists retain their ordered identity checks. Set `-Dhomelab.disableAnimalTemplates=true` to disable this reuse.

The entity section query uses a read-only traversal of the backing list with the original fail-fast iterator semantics. Small client mob and dropped item moves check fire and lava in loaded cells in the same order as the game stream. The game supplies the predicate and still performs every movement and collision response. Use `-Dhomelab.disableEntityQueries=true` to compare the original queries.

The native geometry bridge can keep repeated Catnip meshes and adult animal vertices in an append-only 4 MiB shared Metal buffer for the lifetime of the client. The CPU workers and the Metal kernel can read the same static data alongside streamed vertices. Live poses, phase, light and tint travel with the current commands. A replacement template gets a new range. If shared allocation fails or the table fills, new templates use ordinary batch uploads. This still produces vertices for Iris. It does not replace the final Iris draw pass. Use `-Dhomelab.disableResidentMeshes=true` to compare per-batch uploads.

Standard shafts, motors and gears remember the axis and rotation offset on the individual block entity. Replacing its block state or position invalidates both. Speed and the animation clock stay live. Use `-Dhomelab.disableRotationPlans=true` to recompute these inputs on each draw.

For repeated water checks on ordinary dropped items and supported livestock, the client remembers a previous single-section bounding range. It rechecks live fluid data after the game clears both height maps. Wet transitions, passengers and active sublevels keep the original path. Use `-Dhomelab.disableDryFootprints=true` to disable this shortcut.

On the standard Sodium world path, a successful Create draw establishes the renderer, mesh, layer and pose for repeated motors and relays in the same visible section. Repeated draws still evaluate view distance, stress, rotation speed, position, glow and lighting. Damage overlays, modified parent transforms and unsupported passes keep ordinary dispatch. Use `-Dhomelab.disableMachineSections=true` for comparison.

The client reuses validated item supports and tag queries and tests fractional contacts against live block data. Standard client livestock avoid redundant fire and rider checks. Use `-Dhomelab.disableItemMotion=true` or `-Dhomelab.disableMobWork=true` to compare. The build also specializes private synced-data lookups in two fingerprinted classes in the staged payload. Set `HOMELAB_ENTITY_READS=0` at build time to retain the original lookups.

Plain SimpleBakedModel item passes share immutable faces within one open geometry batch. Pose, illumination, overlay and alpha remain per draw. Animal cutout layers reuse the results of the existing memoized factory. Use `-Dhomelab.disableDrawReuse=true` to turn both off.

The terrain encoder uses a bounded cache of Metal index buffers for multiple ranges with identical uniforms. Set `HOMELAB_DISABLE_TERRAIN_INDICES=1` at launch for individual ranges. Block atlas and light map uploads can use the ANGLE pixel unpack queue when the shared image is bound. Use `-Dhomelab.disableAtlasWork=true` to compare the previous upload path.

A 64-slot client chunk window can reuse a loaded chunk on its owning thread. It never caches missing chunks or block values. Storage mutations and view updates invalidate the window. Use `-Dhomelab.disableLiveChunks=true` to compare.

Standard shader passes check the render thread at entry and upload supported uniforms from their live buffers. Custom uniform classes keep their own upload code. Standard item transforms reuse left and right rotation quaternions while reading translation and scale live. Compare with `-Dhomelab.disableUniformStream=true` or `-Dhomelab.disableItemRotations=true`.

Immediately before ModLauncher writes four selected client classes, the loader can replace same-class calls to trivial private, final or static field getters. The pass inspects the transformed methods and keeps virtual dispatch, synchronized methods and injected behavior. Use `-Dhomelab.disableClientLeaves=true` at launch to skip this step. Set `HOMELAB_CLIENT_LEAVES=0` at build time to omit the loader hook entirely.

The default item path packs plain faces directly into unused batch storage. Only a complete list reserves output vertices. Tinted faces, glint writers, custom quads and nonstandard lists keep their existing rendering paths. Use `-Dhomelab.disablePlainItems=true` for comparisons.

Adult cows, sheep, pigs and chickens can submit their head and body in one native batch. The client checks each bone and its ordered cube identities before drawing. Up to 16 bones can share a parent pose, with up to eight complete cubes per bone. Native code validates the ranges and composes each live local pose before the existing CPU or Metal backend consumes the jobs. Babies, modified parts with children, scaled parts and unsupported models keep the regular traversal. Use `-Dhomelab.disableAnimalRig=true` to disable this optimization.

On normal client ticks, the four stock animals can use the native position and rotation interpolator whenever there is a pending server target. Vanilla setters update the entity and its bounding box. The game still controls head tracking, AI, velocity, collisions and the remaining step count. Players, mounted animals, vehicles and other mob classes keep the original interpolation. Use `-Dhomelab.disableMobStep=true` to compare.

On Zero, a backlog of three or more ticks in a frame activates reduced detail for up to 24 frames after the last burst. In normal multiplayer play, selected stock Create machines beyond 12 blocks can skip up to three consecutive client catch-up callbacks. Each ticker still gets its first update per frame. Distant animations and sounds can lag. The client keeps handling packets, nearby machines, player movement and server updates. Set `-Dhomelab.fullDistantTicks=true` to restore those callbacks. Factory panels more than 16 blocks from the camera can omit their dynamic status icons, bulbs and connection lines during a backlog. The underlying terrain stays in place. Use `-Dhomelab.fullPanelDetail=true` to keep those details.

The client caches up to 64 decoded Create packages per connection during chain conveyor and frogport updates. Cache hits require the same registry provider and equal NBT, including components, contents and destination. The cache copies both its keys and returned stacks. Failed parses and tags larger than 32 KiB bypass storage. Other synchronization fields still pass through the mod on every update. Set `-Dhomelab.disableParcelCache=true` for the original decoder. The `[Parcels]` and `[MachineLoad]` counters are available in profiling builds.

With Minimal particles on Zero, ordinary campfire smoke emitted more than eight blocks from the camera shares a limit of twelve live puffs. Extra catch-up ticks omit new distant puffs. The game still consumes its usual random values. Nearby emissions, signal smoke, cooking and extinguishing retain their usual behavior. Use `-Dhomelab.fullDistantTicks=true` to restore the full smoke effect and the tick behavior described below.

During multiplayer catch-up on Zero, the first tick of each frame runs normally. Extra ticks can use native position and rotation interpolation for eligible vanilla mobs farther than 16 blocks away. Stationary distant dropped items can also update less frequently. This can slow local animations and reduce mod callbacks. The local player and server tick rate are unchanged. Set `-Dhomelab.fullDistantTicks=true` to restore full ticks. Grounded mobs and dropped items check the nearest static support shape before a full search. Small particle, dropped item and mob collision queries on the client thread use a native scan of the current packed section data. The scan covers padded volumes up to 8 × 8 × 8 blocks, including section boundaries. It advances the original cursor only over cells known to be irrelevant. The game evaluates candidate shapes and keeps its normal entity, border and mod callbacks. Packet reads invalidate cached palette flags. The next iterator step reads current storage again. Unrecognized storage and custom chunks use the original iterator. Set `-Dhomelab.disableCollisionScan=true` to disable scanning. In profiling runs `[Collision]` reports cumulative counts every 10,000 supported scans. `[ItemBatch]` and `[QuadSort]` report first use of additional item formats and native index sorting.

On the client thread, stock mobs and items can finish eye-fluid processing early when the live eye cell contains the canonical empty fluid. The previous water flag, tag clear and NeoForge reset still run. Passengers, loaded sublevels and nonempty cells keep the original logic. Set `-Dhomelab.disableDryEyes=true` to compare.

The contact scan accepts exact Create motor, cogwheel and shaft classes with static collision shapes. A per-palette table retains their box coordinates. The native scan reads current cell indices for every sweep, rejects penetrating or unknown shapes and checks for a flush top surface across section boundaries. Set `-Dhomelab.enableItemContacts=true` to enable this experiment. The default retains the full-block scan.

Grounded standard items moving downward with negligible horizontal motion can use a native floor scan when the live padded volume proves a full support surface and no other relevant shapes. Entity collisions, border checks, item ticks and the outer movement callbacks remain active. After a miss the next eight eligible checks use the original collision resolver. With `HOMELAB_PROFILE=1`, one in 64 accepted queries uses the transformed engine to verify the answer. Use `-Dhomelab.disableItemFloor=true` to disable this path.

For translucent Iris batches and orthographic HUD batches that discard the sort state, the native bridge prepares quad centers, sorts them and writes 16- or 32-bit triangle indices. Meshes that require later reordering retain the original path. Set `-Dhomelab.disableQuadSort=true` to disable it. To compare against the packaged client and Sodium, set `JAVA_HOME` to a JDK 21 installation, run `bash Tests/Java/collision.sh /path/to/HomelabMinecraftClient.app` and run `bash Tests/Java/QuadSort.sh /path/to/HomelabMinecraftClient.app /path/to/sodium.jar` with the inner Sodium mod JAR.

The build indexes the bundled library packages for the pinned BootstrapLauncher. The index stores one class path per package and runs the existing package filter. The original walker handles multi-file libraries, unrecognized filters and files outside the bundle. Build with `HOMELAB_INDEX_PACKAGES=0` to disable this optimization. Run `python3 Tests/Java/packages.py /path/to/HomelabMinecraftClient.app` with JAVA_HOME set to JDK 21 to compare the package sets with the original walker.

The build runs the pinned NeoForge class visitor on top-level mod JARs. At startup the loader compares the installed file with the packaged copy in 256 KiB windows and reuses matching class and annotation records. Discovery order, file verification, registration and lifecycle callbacks stay live. Nested archives, merged sources, changed files and unsupported records use FML scanning. Set `-Dhomelab.disableModScan=true` for comparison. With `HOMELAB_PROFILE=1`, `Indexed mod classes` reports available records and `Mod scan hits` reports fully consumed indices.

Each NeoForge bus instance keeps a class index of canonical listener lists. Events still resolve the current listener snapshot and cancellation status on every post. For the bundled Catnip client executor, Create pipe particles, rim splashes and kinetic sounds call their original handlers directly during client block entity updates. Use `-Dhomelab.disableMachineDispatch=true` for the original wrappers.

For vanilla 4,096-cell block state containers, the client caches the packing layout for the current data object. Reads still fetch live words and palette values, including when a fluid query needs the current block. A resize replaces the layout. Custom storage and biome containers retain their original accessors. Set `-Dhomelab.disableFastPalette=true` to disable this path.

Suspension rays and other VoxelShape clip calls share an immutable list of local boxes only for the canonical full cube. The game still tests the current ray and world position and computes the hit direction. Vec3 distance uses the same native square root as JOML. Use `-Dhomelab.disableClipBoxes=true` and `-Dhomelab.disableVectorRoots=true` to compare. Run `bash Tests/Java/WheelMount.sh "$APP"` for vertical and sloped ray cases.

Vanilla client mobs with no freezing ticks skip the support lookup in the frost modifier check. The local player can use the native collision scan. During suffocation checks it skips only vanilla air, preserving the predicate for every non-air block including boundary cells. Set `-Dhomelab.disableFrostGuard=true` and `-Dhomelab.disablePlayerScan=true` to disable these paths individually.

Bus 8.0.5 binds each reflected subscriber to one of two precompiled Java adapters. Static and instance methods keep their own adapted method handles. These adapters remove per-method hidden class generation. The Zero interpreter still executes the mod logic. Run `bash Tests/Java/EventDispatch.sh` and `bash Tests/Java/ModScan.sh /path/to/HomelabMinecraftClient.app` with JDK 21 in `JAVA_HOME` and the original pinned libraries in the local Minecraft installation.

For simulator diagnostics only, build with `HOMELAB_TRACE_TRANSFORMS=1`. Every 1,000 ModLauncher calls, `[Transform]` records cumulative calls, byte changes and time across threads. The timers exclude nested calls on the same thread but include waits, so the totals cannot be subtracted from launch time. For local inspection only, setting the launch environment variable `HOMELAB_CAPTURE=1` in that build also writes selected post-transform classes to `Documents/transform-samples`. Keep those files local. The app never loads classes from this directory.

On Zero the client caches fixed build heights and mirrors the owning thread's chunk slots until a foreign writer appears. Small section queries keep the sorted section order and early abort. The painting path reuses local vertices per sprite and samples tile lighting each frame. Run `bash Tests/Java/EntityFast.sh "$APP"` and `bash Tests/Java/Painting.sh "$APP"` with the packaged app path and JDK 21.

The build resolves Mixin opcode names against the pinned ASM library in the staged app. During startup, the client checks the order and contents of each block state product before using direct offsets to link neighbours. Large definitions use multiple cores. Unrecognized layouts use the original lookup. Use `-Dhomelab.verifyStateLinks=true` to check every property transition on the indexed path or `-Dhomelab.disableStateLinks=true` for the previous algorithm. The verification pass adds work and should be off during timing runs.

Standard walls with identical dimensions reuse geometry by property values. Each material retains its own state map. Set `-Dhomelab.verifyWalls=true` to compare the bounding boxes against vanilla for every reused state or `-Dhomelab.disableWallCache=true` to disable reuse. Full-block checks, occlusion faces, collision bounds and face support tables belong to the current standard voxel shape. Custom shapes use the original checks. Multipart model predicates follow the current state definition. Block model loading uses independent parser contexts for contiguous registry ranges. The resource worker publishes the results in order and remaps each batch's positive model group IDs. Each immutable block state passes its model identifier from parsing to dispatch to avoid formatting the same property list twice. Use `-Dhomelab.serialModels=true` for serial loading. The bakery loads the dependencies of each shared single-variant multipart object once per construction. It also skips duplicate parent resolution after checking that the referenced block models have no custom geometry or overrides. During each resource reload, the bakery reuses the selector list contents for repeated instances of the same vanilla multipart definition with single variants. Each state gets a separate baked wrapper and selector cache. Weighted variants and custom model classes follow the regular bake path.

The client filters TRACE and DEBUG before constructing Log4j events. INFO and higher levels still go to the console captured by UIKit and to `logs/latest.log`. Build with `HOMELAB_DEBUG_LOGS=1` or `HOMELAB_TRACE_CLASSES=1` to use the loader's diagnostic logging configuration.

For the pinned JEI 19.76.1.484, the default search storage keeps the original ingredient identities and text aliases in memory. Each literal substring search scans UTF-16 keys with one statically linked native call per storage. JEI still supplies the recipes, filters, prefixes and UI. Only the private anvil used to calculate recipes skips broadcasting inventory changes while it has no listeners. Installing a listener or synchronizer restores normal broadcasts. Use `-Dhomelab.luceneSearch=true` to compare the original Lucene storage. Run `bash Tests/Java/ingredients.sh /path/to/HomelabMinecraftClient.app` with JAVA_HOME set to JDK 21 for a comparison against the bundled JEI implementation.

Compare warm launches with `python3 Tests/startup.py baseline.log candidate.log`. Use the same pack and endpoint with one connection per process. The input timer runs from client start to the first in-world cursor grab. It excludes Microsoft authentication. Intermediate durations use whole-second game timestamps. For simulator logs with one-second frame samples, the checker also estimates the connection-to-input duration to the nearest second. The checker compares model and ingredient counts, cache coverage and missing asset warnings without printing login arguments.

The disk cache in `Documents/cache/homelab-leaf-v1.bin` contains only Ube's Delight voxel data. It rebuilds after a pack or geometry change.

The first resource load uses `Documents/cache/homelab-quad-v1.bin` to reuse standard baked block faces. Each entry contains the input geometry, transformation, atlas coordinates, vertex data and facing. The current reload supplies sprites and model objects. Custom face data and arbitrary rotations bypass the cache. A warm cache uses native code to look up all 25 input words. Misses and long probe sequences use the original Java lookup. Set `-Dhomelab.disableNativeQuads=true` to use Java for all queries. The reader checks the pack and implementation fingerprint, file length, checksum and record bounds. Invalid data triggers a rebuild. Set `-Dhomelab.disableQuadCache=true` for a baseline or `-Dhomelab.verifyQuads=true` to recompute each hit and compare it with the live bakery. Run `bash Tests/Java/quads.sh /path/to/HomelabMinecraftClient.app` to check invalidation and corruption handling.

Animated RGBA sprites on the shared block atlas use a Metal blit batch. Each sprite is copied before the next animation tick can reuse its scratch buffer. Mipmaps, custom formats and shader packs keep the original upload path. Set `-Dhomelab.disableAtlasBatch=true` for comparison. Test the GL/Metal handoff with `bash Tests/Rendering/timeline.sh "$APP" "$UDID"`. Use `bash Tests/Java/HudBar.sh "$APP"` and `bash Tests/Java/Wheel.sh "$APP"` to verify the HUD draw order and the cached light directions used by Create.

On Zero, standard shader instances only bind the numbered samplers that survived shader linking. Reloading shader locations invalidates this selection. ANGLE already renders the scene on Metal. The optional `-Dhomelab.metalPresent=true` path sends the final full-size main target to a native Metal pass. This setting only affects presentation. It falls back to the normal blit if sharing or synchronization is unavailable. Run `bash Tests/Rendering/present.sh /path/to/HomelabMinecraftClient.app` with a simulator build and a booted simulator to verify the compiled Metal shader against a four-corner color pattern.

The Xcode target enables native Metal solid and cutout terrain on both platforms. Set `HOMELAB_METAL_TERRAIN=0` for comparison. This selects `-Dhomelab.metalTerrain=true` independently of the final blit. Sodium still builds and culls chunk meshes. The native pass shares the color, depth, block atlas and light map with ANGLE. It mirrors up to 96 MiB of vertex buffers and invalidates them on arena uploads. The pipeline handles the pinned compact Sodium and Veil layouts without mipmaps. Unsupported draws and sorted translucent geometry continue through ANGLE. This experimental path adds GPU synchronization and can reduce frame rate. Run `bash Tests/Rendering/terrain.sh /path/to/HomelabMinecraftClient.app` with a simulator build to check packed vertices, winding and depth. In-game logs report native passes, batches, synchronization sequence and fallback counts. Run `bash Tests/Rendering/timeline.sh /path/to/HomelabMinecraftClient.app` to check bidirectional ANGLE and Metal ordering through a 32-bit rollover and the single-use fallback.

Biome corner selection uses a statically linked arm64 calculation. The world still supplies the biome. On Zero with Fast graphics, precipitation has a three-block radius. Set `-Dhomelab.fullWeather=true` to restore the five-block radius. Fancy graphics keeps its full radius. The Zero weather renderer also caches the fixed per-column rain and snow random sequence. Heights, light and biome queries remain live. Run `bash Tests/Java/weather.sh /path/to/HomelabMinecraftClient.app` with JAVA_HOME set to JDK 21 to compare the samples against the bundled client. The FPS overlay counts submitted frames and can exceed the display refresh rate.

## Offline coverage

With JDK 21 in `JAVA_HOME`, run `bash Tests/performance.sh "$APP"` on macOS. An optional second argument points to the original Minecraft libraries directory. This verifies the pinned mod archives and runs the Java and JNI suites without starting the game. The belt fixture checks controller branching, five slopes, four parts and five load states against the pinned renderer and model bounds. This is synthetic coverage. It does not create a live inventory or exercise every feature of every mod. For the simulator, run the geometry, terrain and framework tests below separately.

## Simulator regression

For an opt-in CPU trace, set the launch environment variable `HOMELAB_PROFILE=1`. On entering a world, a daemon samples the render thread up to 2,200 times and writes elapsed milliseconds and Java method names to `Documents/render-samples.txt`. The client logs frame counts and elapsed time in five-second windows in `Documents/game.log`. `[GeoTrace]` records native vertex counts by type and CPU or Metal processing time, including synchronous Metal waits. `[Occlusion]` reports cumulative depth checks, rejections, pending results and camera mismatches. Use a continuous in-world interval with no menus. Exclude the first interval and compare matching views after sampling ends. Sampling adds overhead. Ordinary launches leave tracing off.

Each `[FrameBudget]` line reports the 95th percentile frame interval, the number of frames over 16.67 ms, total client ticks, peak ticks per frame and mean milliseconds per frame spent inside and outside `Minecraft.tick()`. Time outside those calls includes rendering, queued work and waits. A menu or loading overlay resets the measurement window.

After building the simulator app in Xcode, set `JAVA_HOME` to JDK 21 and boot a simulator. Use the app in Xcode's `Build/Products/Debug-iphonesimulator` or `Build/Products/Release-iphonesimulator` directory so the test can link the matching VM objects.

```sh
bash Tests/Runtime/frameworks.sh "$APP"
bash Tests/Input/grab.sh booted "$APP"
bash Tests/Runtime/frameworks.sh "$APP" booted --fluids
bash Tests/Java/Wheel.sh "$APP"
bash Tests/Java/Factory.sh "$APP"
bash Tests/Java/Parcels.sh "$APP"
bash Tests/Java/MapPixels.sh "$APP"
bash Tests/Java/Smoke.sh "$APP"
bash Tests/Rendering/terrain.sh "$APP" booted
bash Tests/Rendering/geometry.sh "$APP" booted
```

The first test boots the static Zero interpreter, checks the module image and trust store and loads the packaged LWJGL, OpenAL, FreeType, ANGLE and GLFW libraries without an account or server. Zero resolves its home to the executable's `lib` directory, so the boot image is at `lib/lib/modules` relative to the app. The second test exercises the packaged input framework. Without an app argument the input test builds an isolated bridge for CI.

The framework test also replays 4,096 synthetic conveyor vertices on Zero. It checks UVs bit for bit and reports median times over 15 runs. The Java reference writes only UVs. The native CPU timing includes batch packing, JNI and complete vertex conversion. Neither time measures a game frame or GPU rendering. The desktop Java checks cover the pinned Create signatures, sprite and orientation caches, map colors and smoke lifetime. The Metal checks compare terrain visibility and vertex outputs on the simulator.

The `--fluids` probe runs Catnip's packaged face renderer with a test atlas sprite and a direct byte buffer. It compares all six directions, tint, light, normals and UVs, then times 128 identical faces with the scalar renderer and the cached native CPU batch. Both measurements exclude the game loop, driver and presentation. The fixture lives in the temporary test directory only.

It also verifies 1,024 matrix pairs including raw floating-point bits, self-copies and subclass behavior. A separate fixture compares 16,384 live palette reads, replacing the simulated section and changing its contents between trials. Its timing includes the data identity check and excludes chunk routing and world callbacks.

The same probe alternates JOML and native pose composition for 320 synthetic parts with 64 vertices each. Both variants pack their matrices and submit through JNI to the same CPU vertex kernel. It checks the complete output on every pass and reports medians over 21 timed pairs after two warm-up pairs. The test isolates pose preparation and submission. Use the in-world frame budget to evaluate playability.

Use an arm64 iOS Simulator build of static OpenJDK Mobile Zero. Both builds call JNI_CreateJavaVM with -Xint and the same 2 GiB heap ceiling. A desktop JDK, including one launched with -Xint, cannot substitute for Zero. Simulator builds fail if the static runtime inputs are absent.

Set `HOMELAB_SIM_ZERO_HOME` to the simulator link directory (default `build/zero/simstage`). It must contain the arm64 simulator VM archive `ui.a`, `libffi.a`, the static JNI and storage adapters `bundlejni.o` and `storage.o`, `verify.o`, and the management objects under `verify/{management,ext}`. Set `HOMELAB_ZERO_MODULES` to the matching full module image used for device testing (default `build/zero/modules.new`). These are local build inputs. The java.base-only image is insufficient for NeoForge.

Set `HOMELAB_JAVA_RESOURCES` to the matching JDK home (tested with 27.0.1.1), or stage its data under `build/zero/resources/` with the original `lib/` and `conf/` layout. Both SDKs need the time zone database, JAR filesystem provider, security policy and configuration files listed in `Scripts/stage-runtime.sh`. Keep `JAVA_HOME` on the JDK 21 build toolchain.

The tinygl4angle bridge reports OpenGL 3.3 but lacks texture buffers for Flywheel's instanced lighting. The bundled client mod tells Flywheel to fall back to standard rendering on this bridge. To verify, leave the Flywheel backend at `DEFAULT`, join a world with Create installed, check the terrain and HUD, then open the pause menu and return to the world.

For a device archive, the project defaults to `build/zero/physical`. Set `HOMELAB_DEVICE_ZERO_HOME` to override that path. Use the corresponding **iPhoneOS** arm64 archive `ui.a`, `bundlejni.o`, `verify.o`, `management/*.o`, and `ext/*.o` (locally under `build/zero/physical`), with the device libffi archive at `build/zero/libffi.a`. Supply the same `HOMELAB_ZERO_MODULES` for both SDKs. The stock device snapshot includes only java.base. Do not compare its startup against the full client image or use it for a modded TestFlight build.

Convert a separate copy of the runtime with `python3 Scripts/simulator.py /path/to/AngelAuraAmethyst.app`, boot an arm64 iPhone simulator, and run `bash Scripts/run-simulator.sh /path/to/converted/AngelAuraAmethyst.app booted`. Check for `OpenJDK 64-Bit Zero VM` in Documents/game.log before comparing startup and in-world frame rates. Simulator results do not establish device signing, memory pressure or TestFlight eligibility.


## Scope

- Basic taps map to GLFW mouse presses. The full Amethyst controller editor, clipboard and external URLs are not connected.
- In `--voice-test` mode, VoiceLoader loads Java Opus from Simple Voice Chat 2.6.22 in isolation. VoiceCheck encodes and decodes ten silent 20 ms mono frames. The --voice-test mode also loads the mod with native codecs and voice chat disabled. OpenAL uses null output. No microphone permission is requested.
- Inspect Documents/game.log and Documents/voice-result.txt inside the app container. Set `HOMELAB_TRACE_CLASSES=1` when packaging to collect class initialization and native library events in Documents/trace.log. Check for Rapier3D initialization and homelab_rapier library loads separately from Homelab mod discovery. The renderer can log shader and framebuffer errors.

## Fastlane and TestFlight

Use the standard **App Store Connect** distribution method for Xcode uploads. Leave **TestFlight Internal Only** off (`testFlightInternalTestingOnly=false`). This keeps the build eligible for external testing. Submitting a build to Beta App Review and inviting testers are separate distribution steps.

The current TestFlight build sets `ITSAppUsesNonExemptEncryption` to Boolean false. The bundled Java client uses standard encryption outside the Apple operating system. This declaration assumes TestFlight testing with no French App Store distribution. Review [Apple's export compliance table](https://developer.apple.com/help/app-store-connect/reference/app-information/export-compliance-documentation-for-encryption/) before distributing on the French App Store or changing the encryption in the runtime or mods. If Apple requires documents, update the declaration and use the code supplied after approval.

Run all commands in HomelabMinecraftClient. The workflow is local to this fork. It does not dispatch remote builds, sync signing files from a separate Git repository or upload the private game IPA to GitHub.

1. Prepare an isolated Apple Silicon macOS runner with labels self-hosted, macOS, ARM64, homelab-minecraft. Install Xcode, JDK 21, Ruby 4, Bundler and the private runtime and game inputs above. Do not put the signing runner on untrusted pull request jobs. The checks workflow uses GitHub-hosted macOS.
2. Configure the testflight environment in this repository. Set variables AMETHYST_APP (absolute path to an original device app), ZERO_ROOT (absolute path outside the checkout containing modules.new, libffi.a and physical/), IOS_PROFILE_PATH (absolute path to an App Store profile for com.nowcent.homelab.minecraftclient) and IOS_SIGNING_IDENTITY (installed Apple Distribution identity). Install the identity in the runner's unlocked signing keychain. Store ASC_KEY_ID, ASC_ISSUER_ID and ASC_KEY_BASE64 (base64 .p8 contents) as environment secrets. Use an app-specific API key where possible. Limit deployment to reviewed main commits.
3. Create the App Store Connect record and any external testing group before the first upload. Only distribute content you are authorized to distribute. The JVM, native libraries and modified game content need separate validation against Apple's distribution requirements.
4. Once the workflow lands on main, open Actions → Homelab Minecraft TestFlight → Run workflow. Set version_number and optionally build_number. Leaving the build blank selects the latest TestFlight number for that version plus one. The first build is 1. Internal uploads use the app's automatic internal groups. Public testing requires an existing external group and What to Test text and requests beta review. Release notes appear in the workflow summary.

Local commands:

```sh
bundle install
ruby Tests/release_test.rb
bash Tests/Input/grab.sh
bundle exec fastlane ios build   # ad hoc iPhone IPA; AMETHYST_APP required
bundle exec fastlane ios signed  # provision, sign and verify without upload
bundle exec fastlane ios beta    # explicitly uploads to App Store Connect
```

For local signed builds set VERSION_NUMBER and BUILD_NUMBER to the desired values. For public testing also set DISTRIBUTION=public, EXTERNAL_TESTING_GROUP and CHANGELOG. A successful upload does not guarantee beta review approval or JIT support.

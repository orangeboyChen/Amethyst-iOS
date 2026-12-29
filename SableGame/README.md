# SableGame for iPhone

This experimental iPhone target embeds the Amethyst runtime and starts the Java edition client with NeoForge. It reuses the upstream native input and ANGLE bridges in ../Natives. All private game files are staged locally. The main launcher build is independent.

## Build for an iPhone

Use an Apple Silicon Mac with Xcode, Python 3 and JAVA_HOME pointing at JDK 21. The tested runtime is the unmodified AngelAuraMC/Amethyst-iOS Actions artifact 12090496125. Unpack the ZIP and its IPA in a temporary directory. Do not run simulator.py on the phone runtime.

Install Minecraft Java Edition 1.21.1 and NeoForge 21.1.267 locally first. The scripts read libraries and asset index 17 from ~/Library/Application Support/minecraft. The NeoForge profile needs the JARs in mods.sha256 plus voicechat-neoforge-1.21.1-2.6.22.jar in its mods directory. The build stages game assets inside the private app for offline loading. Do not redistribute the resulting game bundle.

From this directory:

```sh
bash build-iphone.sh /path/to/Payload/AngelAuraAmethyst.app
```

The output is build/SableGame-iphoneos.ipa, an arm64 archive with an ad hoc signature. Use a compatible development profile to sign the executable and embedded libraries before installation. The tested nightly includes ANGLE targeting iOS 26.5. The JVM currently uses interpreter mode and a 4 GiB maximum heap. Simulator success does not verify iOS memory limits, executable memory availability, native library loading or physical device gameplay.

## Microsoft sign-in

Register an Entra public mobile client supporting personal Microsoft accounts, configure the custom redirect URI `dev.local.sablegame://auth` and obtain the required Minecraft Services application approval. Build with `SABLE_MS_CLIENT_ID` set to the public application UUID. Never supply a client secret. If the registration is missing, the Microsoft button explains the configuration requirement. The offline button starts the menu without Quick Play.

Authentication uses the system browser, PKCE and a one-time state. The app exchanges the Microsoft session for Xbox, XSTS and Minecraft tokens and checks the Java profile before launching. Only the refresh token is kept in the device-only Keychain. The game session is passed to the JVM in memory. Clear the local login from the startup screen to switch accounts. Only use trusted mods, as they run in the game process.

## Simulator regression

On a separate copy of the runtime, run python3 ios/simulator.py /path/to/AngelAuraAmethyst.app. Boot an arm64 iPhone simulator and use bash ios/run.sh /path/to/converted/AngelAuraAmethyst.app booted [host:port]. The optional host pre-fills the login form. After login, a non-empty address starts Quick Play. This installs into a dedicated simulator container and resets the test options and voice profile. The JVM can take several minutes to reach the menu.

## Scope

- Basic taps map to GLFW mouse presses. The full Amethyst controller editor, clipboard and external URLs are not connected.
- VoiceLoader loads Java Opus from Simple Voice Chat 2.6.22 in isolation. VoiceCheck encodes and decodes ten silent 20 ms mono frames. The --voice-test mode also loads the mod with native codecs and voice chat disabled. OpenAL uses null output. No microphone permission is requested.
- Inspect Documents/game.log, Documents/trace.log and Documents/voice-result.txt inside the app container. Check for Rapier3D initialization and sable_rapier library loads separately from Sable mod discovery. The renderer can log shader and framebuffer errors.

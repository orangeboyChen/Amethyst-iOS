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

## Fastlane and TestFlight

Run all commands in SableGame. The workflow is local to this fork. It does not dispatch remote builds, sync signing files from a separate Git repository or upload the private game IPA to GitHub.

1. Prepare an isolated Apple Silicon macOS runner with labels self-hosted, macOS, ARM64, sablegame. Install Xcode, JDK 21, Ruby 4, Bundler and the private runtime and game inputs above. Do not put the signing runner on untrusted pull request jobs. The checks workflow uses GitHub-hosted macOS.
2. Configure the testflight environment in this repository. Set variables AMETHYST_APP (absolute path to an original device app), APP_IDENTIFIER, SABLE_MS_CLIENT_ID, IOS_PROFILE_PATH (absolute path to an App Store profile) and IOS_SIGNING_IDENTITY (installed Apple Distribution identity). Install the identity in the runner's unlocked signing keychain. Store ASC_KEY_ID, ASC_ISSUER_ID and ASC_KEY_BASE64 (base64 .p8 contents) as environment secrets. Use an app-specific API key where possible. Limit deployment to reviewed main commits.
3. Create the App Store Connect record and any external testing group before the first upload. Only distribute content you are authorized to distribute. The JVM, native libraries and modified game content need separate validation against Apple's distribution requirements.
4. Once the workflow lands on main, open Actions → SableGame TestFlight → Run workflow. Set version_number and optionally build_number. Leaving the build blank selects the latest TestFlight number for that version plus one. The first build is 1. Internal uploads use the app's automatic internal groups. Public testing requires an existing external group and What to Test text and requests beta review. Release notes appear in the workflow summary.

Local commands:

```sh
bundle install
ruby tests/release_test.rb
bash tests/grab.sh
bundle exec fastlane ios build   # ad hoc iPhone IPA; AMETHYST_APP required
bundle exec fastlane ios signed  # provision, sign and verify without upload
bundle exec fastlane ios beta    # explicitly uploads to App Store Connect
```

For local signed builds set VERSION_NUMBER and BUILD_NUMBER to the desired values. For public testing also set DISTRIBUTION=public, EXTERNAL_TESTING_GROUP and CHANGELOG. A successful upload does not guarantee beta review approval or JIT support.

The hosted checks run the actual standalone JNI grab entry point and event pump against menu and world mode changes. World drags rotate the view with relative motion, a stationary tap clicks, and the pause control sends Escape. Opening a menu, losing focus and detaching the view release pending touches. The automated regression drives these transitions without signing in or joining a server.

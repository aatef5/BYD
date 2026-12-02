# BYD COMMAND ASSIST

An independent offline fork of [BYD Assistant NG](https://github.com/3freet/BYD-Assistant-NG).
Package: `com.bydcommandassist`. Installs alongside the upstream release.
Initial target: BYD Qin Plus 2023, DiLink 3. Target languages: English and Egyptian colloquial Arabic.

## Status

Experimental APK published at https://github.com/aatef5/BYD/releases/tag/v1.3.0-offline-prototype.
The cloud build, unit-test task, native compilation, offline package checks and APK signature verification
passed. No vehicle installation or runtime testing has been performed here. The office network blocks
local build dependencies, so GitHub's servers produced the APK. No content is written to SYNC.

## Offline behavior

- Vosk performs recognition locally; the language is selected before speaking. No Google speech service.
- Qwen2.5 0.5B Q4_K_M runs through llama.cpp on the head unit CPU. No API key or hosted inference.
- Short conversation history stays in RAM and clears when the activity is recreated or Clear is pressed.
- Egyptian command phrases are matched locally. Chat output cannot call tools or execute car commands.
- A/C, volume, media, app launch and front window examples are recognized. Other registry controls
  are available through the Car commands catalog, or the exact `set <command.id> <value>` text syntax.
- Car changes require confirmation. Existing upstream domain restrictions remain in force.
- Replies use an installed offline Android TTS voice when available. If there is no local voice,
  replies are shown as text. The APK does not supply a TTS engine or Egyptian voice.
- Model files are included at build time and copied to app storage at first use. No runtime model download.
- Android INTERNET permission remains necessary for the original local ADB connection. The offline
  entry point does not invoke Gemini, web search, update checks or online greetings. This is not an
  OS-enforced network sandbox. Streaming media and online maps in other apps still need their own internet.

## Build outside the office laptop

1. Create a separate GitHub repository and push this project to its `main` branch.
2. Open Actions → BYD COMMAND ASSIST APK → Run workflow (a push to main also runs it).
3. The runner downloads the speech/chat models and a pinned llama.cpp checkout, runs unit tests,
   builds a release APK, and verifies that native engines and all three models are inside the package.
4. Download the `BYD-COMMAND-ASSIST-APK` artifact from the successful run and extract its `.apk`.
5. Keep the matching source archive with any APK you distribute, in accordance with GPL-3.0.

The configured project repository is https://github.com/aatef5/BYD. See its Actions tab for the latest build.
The initial workflow uses the upstream project's fallback debug signing for an installable prototype.
Different clean CI runs can use different keys; reinstalling such a build may require uninstalling the
previous prototype, deleting its data. Set up a stable release keystore before distributing updates.

For a local build with JDK 21 and the Android SDK on a network that permits the dependencies:

```powershell
./tools/prepare-offline.ps1
./gradlew.bat :app:testDebugUnitTest :app:assembleRelease
./tools/verify-offline-apk.ps1
```

Internet is needed on the build computer to obtain dependencies and models. It is not needed for
in-app command matching, recognition or conversation after installation.

## First installation and testing

Install for the main Android user: `adb install --user 0 <apk>`.
Enable head-unit ADB debugging and authorize the app's local ADB connection when prompted.
Grant microphone access. Enable this app's accessibility service to use the wheel button.
Only one assistant should own the same wheel trigger. The offline app does not disable BYD's assistant.
The initial UI uses the upstream default mic key; other key codes need adaptation/testing.

Start parked with text commands and car controls disabled. Check local conversation and audio first,
then enable car controls and verify supported comfort features on this exact firmware.
Test voice recognition and conversation again with Wi-Fi/mobile internet unavailable.

## Compatibility and performance limits

The existing base targets arm64 and Android 10+ head units and contains DiLink 3/4/5 feature detection.
An app installing does not prove its vehicle controls work. Firmware permissions and available equipment
vary; neither this fork nor upstream guarantees every BYD. The car's own feature table is preferred,
but upstream has fallback behavior when it cannot read that table; universal compatibility is not certified.
No car testing was performed here, including on Qin Plus 2023.

The Arabic Vosk MGB2 model is general Arabic, not a dedicated Egyptian dialect recognizer. Egyptian
phrase handling and a dialect prompt do not prove recognition or conversation quality. Qwen 0.5B is
compact and can make mistakes; it is not equivalent to Gemini. Measure latency, memory use, heat and
Arabic quality on the head unit before choosing larger speech/chat models.

The English speech download is about 40 MB and Arabic about 318 MB; the chat model adds several hundred
MB. Allow multiple GB of free storage for installation, unpacking and model working memory. The exact
APK size and RAM requirement must be measured from a successful build and device run.

## Attribution

The app remains GPL-3.0: retain `LICENSE` and `NOTICE.md`. Model and native-library attribution is
packaged under `assets/licenses`. Speech models and Qwen use Apache-2.0; llama.cpp uses MIT.
See [Vosk models](https://alphacephei.com/vosk/models),
[Qwen model](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF), and
[llama.cpp](https://github.com/ggml-org/llama.cpp).

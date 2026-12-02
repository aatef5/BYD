# Build status — 2 December 2026

The APK is built and published at https://github.com/aatef5/BYD/releases/tag/v1.3.0-offline-prototype.
Verified app source commit: `4c84e6a046f656495148d33188ffa82f478e3306`.
The build/unit-test run and subsequent signature/package verification passed on GitHub.
It remains an experimental prototype pending device testing.

## Completed source changes

- Separate application identity and BYD COMMAND ASSIST launcher name.
- Offline entry screen, selected Arabic/English Vosk recognition, Egyptian command phrases.
- Local Qwen inference through a pinned llama.cpp JNI integration.
- Local command catalog and confirmation, reusing upstream comfort-control restrictions.
- Offline TTS voice selection with visible text fallback.
- Startup update checks and online greeting path disabled; launcher and wheel trigger enter offline UI.
- GitHub Actions build with model preparation, tests, APK packaging checks and artifact upload.
- Original GPL license, attribution and source retained.

## Checks run

- PowerShell script syntax: passed.
- Android manifest and all resource XML parsing: passed.
- Git whitespace validation: passed.
- Gradle invocation: blocked by the office network's download filter.
- Standalone local Kotlin/JUnit test attempt: blocked by office filtering.
- Cloud `:app:testDebugUnitTest :app:assembleRelease`: passed, run 46866389202.
- Android/Kotlin and JNI compilation: passed in the cloud build.
- APK Signature Scheme v2 verification: passed with Android debug signing.
- APK label `BYD COMMAND ASSIST`, package `com.bydcommandassist`, arm64 and all bundled models: verified.
- Release publication: passed, run 46868634389.
- Physical installation, vehicle behavior, runtime memory and dialect quality: not tested here.

## Required next step

Download the prerelease APK and test on the intended head unit while parked. The APK includes the
speech and chat models; offline spoken replies additionally require an installed local TTS voice.
This remote build did not modify office network settings.

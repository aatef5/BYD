# Build status — 2 December 2026

The APK has **not** been built. No GitHub repository or workflow run has been created.
The source is an uncompiled prototype; it is not a verified installable release.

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
- Standalone Kotlin/JUnit test attempt: blocked; downloaded JAR URLs returned HTML filter pages.
  No unit tests were executed successfully.
- Android/Kotlin compilation, JNI compilation, APK signature/install checks and vehicle testing: pending.

## Required next step

Connect GitHub access so the prepared project can be pushed to a separate repository and the
`BYD COMMAND ASSIST APK` workflow can run. Build failures must be fixed and the successful artifact
verified before presenting an APK as available. This is a remote-build workaround; office network
settings are not modified.

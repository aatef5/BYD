# BYD COMMAND ASSIST 1.3.1 — original interface, offline engine

A separate app based on BYD Assistant NG, with local English/Arabic speech recognition,
Egyptian colloquial command phrases, and local Qwen conversation. The speech and chat models
are inside the APK; there is no Gemini API key or runtime model download.

The original BYD Assistant NG home screen, navigation and settings layout are restored.
Online API setup is replaced with offline model status. The microphone uses bundled local
recognition and command handling. The original command registry and vehicle controller are reused.
Explicit English/Arabic control names and supported values are recognized locally; natural-language
coverage and conversation quality are not equivalent to Gemini.

Application ID: `com.bydcommandassist`. Architectures: arm64 and x86_64. Version: 1.3.1.
The Vosk/JNA release-shrinker crash (`Can't obtain peer field ID`) is fixed with native binding
preservation rules. Runtime checks exercise the minified release and both speech models.

Publication requires a successful cloud build and Android Automotive runtime verification.
The release workflow also verifies APK signature, application name/ID, and packaged engines/models.

This is an experimental prototype, not a vehicle-certified release. No Qin Plus 2023 or other
BYD vehicle testing has been performed. Feature support depends on head-unit firmware and
permissions; compatibility with every BYD cannot be guaranteed. Egyptian recognition accuracy,
conversation quality, latency and memory use require device testing.

Spoken replies require an installed offline Arabic/English Android TTS voice. If absent, replies
are displayed as text. The bundled Arabic recognition model is general Arabic rather than a
model trained specifically for Egyptian dialect.

The APK is large because the models are bundled. Allow several GB of free storage for installing
and unpacking them. Install for the main user with `adb install --user 0 <apk>`. Enable head-unit
ADB debugging and authorize local ADB access for car controls. Begin testing while parked.

This initial prototype uses Android debug-key signing, not a private production release key.
Future builds signed by a different key may require uninstalling this prototype first, deleting
its local data. If Android reports a signature conflict with 1.3.0, uninstall only BYD COMMAND
ASSIST before installing this release. The original BYD Assistant NG can remain installed because
the package differs.

The matching GPL-3.0 app source and pinned model/native preparation script are attached. Retain
LICENSE, NOTICE.md and third-party attributions when redistributing. Refer to OFFLINE-README.md
in the source for setup, supported command examples and limitations.

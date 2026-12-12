# BYD COMMAND ASSIST Commands 1.3.1

Offline car commands only, with English/Arabic recognition and Egyptian command phrases.
Original BYD Assistant NG home screen and styling, with relevant command settings.
No AI conversation, Qwen weights or llama.cpp conversation engine. Unknown requests show
command examples. APK checks explicitly reject packaged chat models and engines.

Package: com.bydcommandassist.commands. Label: BYD COMMAND ASSIST Commands.
This edition installs alongside the existing AI version. Only one accessibility service
should handle the same steering-wheel microphone trigger.

Cloud publication requires a successful build, unit tests, APK checks and minified-release
Android Automotive runtime verification. The simulator is not BYD firmware; physical
BYD controls and universal model compatibility remain unverified.

Select Arabic or English in Settings → Assistant → Reply language. Auto follows the app language.
The bundled Arabic model is general Arabic. Egyptian recognition quality needs device testing.
Spoken replies require an installed offline Android TTS voice. Local ADB setup is needed for
vehicle-specific controls. Allow several GB of free storage for installation/model unpacking.

This prototype uses a CI debug signing key. Matching GPL-3.0 source and third-party attribution
are attached. See OFFLINE-README.md for commands, build instructions and limitations.

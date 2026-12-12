# BYD COMMAND ASSIST Commands

Separate offline car-command edition of BYD Assistant NG. Application ID:
`com.bydcommandassist.commands`. Installs alongside BYD COMMAND ASSIST with AI conversation.

The original home screen, microphone, navigation, theme and car settings are retained.
Assistant settings show the offline speech controls. Conversation, memory and live-broadcast
categories are omitted. No Qwen model, GGUF file or llama.cpp conversation engine is packaged.
Unrecognized requests receive command examples; there is no general AI conversation.

Offline commands include supported HVAC/window controls, volume, media and app opening.
They reuse the original registry, controller, value validation and permission checks.
Examples: “turn on AC”, “volume down”, “open driver window”, “شغل التكييف”, “وطي الصوت”,
“افتح شباك السواق”, “ظبط درجة حرارة التكييف على اتنين وعشرين”. Unsupported or ambiguous
requests are rejected rather than guessed. Actual controls depend on firmware and permissions.

Choose Arabic or English in Settings → Assistant → Reply language. Auto follows the app language.
Egyptian phrases are included, but the Arabic recognition model is general Arabic rather than
a model trained specifically for Egyptian dialect. Spoken confirmations require an installed
offline Android TTS voice; text feedback remains available.

## Build and verification

The commands-only branch builds through the BYD COMMAND ASSIST APK workflow. It packages the
English/Arabic Vosk models, verifies that both models exist and rejects any GGUF/chat engine
inside the APK. Models require internet on the build computer, not for command recognition.
The app retains INTERNET permission for the original local ADB vehicle connection and optional
app update features. It is not an OS-enforced network sandbox.

Cloud runtime checks use the minified release: JNA initialization, both speech models, truthful
volume read-back, rejection of conversation requests, and the original screens/microphone.
The community DiLink cockpit on Android Automotive is not BYD firmware. No Qin Plus or other
real vehicle control testing has been performed; universal BYD compatibility is not established.

Install for the primary head-unit user, grant microphone access, configure the original local ADB
link for vehicle commands, and select this app's accessibility service for the wheel trigger.
Only one assistant should own the same wheel trigger. Test comfort controls while parked.
Allow several GB of storage for the APK, unpacked speech models and runtime working memory.

This prototype uses CI debug signing. Future updates with a different certificate can require
uninstalling this commands-only edition first, deleting its local data. Its package differs from
the AI edition and the original BYD Assistant NG.

GPL-3.0 app source, LICENSE, NOTICE.md and model attribution are retained. Vosk speech models use
Apache-2.0. See tools/prepare-offline.ps1 for model downloads and packaged attribution.

[Commands-only release and APK](https://github.com/aatef5/BYD/releases/tag/v1.3.1-car-commands)

[AI conversation edition](https://github.com/aatef5/BYD/releases/tag/v1.3.1-original-ui-offline)
remains separate. Original project documentation: [README.upstream.md](README.upstream.md).

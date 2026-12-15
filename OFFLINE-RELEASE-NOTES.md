# BYD COMMAND ASSIST Commands 1.3.3

A short two-tone listening chime replaces the spoken readiness phrase. The microphone starts after
it finishes. Replies use bundled neural-generated Piper recordings in English and Arabic, with no
runtime TTS dependency or network. English uses LJSpeech; Arabic uses Kareem (Jordanian Arabic,
not an Egyptian-specific voice). Model cards and provenance are included with the generated audio.

Offline command understanding accepts polite requests and common paraphrases, including switching
on A/C, rolling down an explicitly named window, lowering volume, and Egyptian polite prefixes.
This is bounded local command parsing, not Gemini or general AI conversation. Unknown, ambiguous,
negated and multi-control requests still require a clearer command.

Choose Arabic explicitly to recognize Arabic or Egyptian speech while keeping the UI in English.
Auto follows the interface language and does not detect the spoken language. The setting now states
this clearly. The general Arabic Vosk model remains; accent/cabin accuracy requires testing in the car.

Adds an optional NG Live microphone profile: VOICE_COMMUNICATION, then VOICE_RECOGNITION,
16 kHz first. The current working MIC default is preserved. These input types select Android's audio
path, not a different physical microphone. Compare diagnostics in the car before choosing a profile.

The banner still closes after the local reply. No new car signal IDs or conversation model added.
Cloud release tests cover minified runtime, independent synthetic English commands, natural wording,
negative requests, local playback and original UI. They cannot validate actual cabin acoustics or car hardware.

Package com.bydcommandassist.commands. CI prototype signing may require uninstalling only the older
commands-only app before installation; this clears setup. Source and build scripts accompany the APK.

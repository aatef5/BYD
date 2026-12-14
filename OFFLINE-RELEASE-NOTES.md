# BYD COMMAND ASSIST Commands 1.3.2 — voice and recognition fixes

Fixes the commands-only edition's dependency on an installed Android TTS engine. English/Arabic
status recordings are now bundled and play locally. They are short synthetic prompts; full control
details remain on screen. A ready prompt tells you when to speak.

Uses MIC input with 48 kHz → 16 kHz conversion and alternate input choices. Adds English command
vocabulary, confidence/unknown rejection, and support for AC spoken as A C and driver's window.
No arbitrary fuzzy matching or new BYD signal IDs. Adds a voice test, typed command test and
recognition/input/dispatch diagnostics. Speaking state ends when playback ends.

Test with the screen microphone first. For the wheel trigger, turn off the other assistant in Car
settings; this Qin Plus had BYD's own assistant enabled on the same trigger. Choose English or Arabic
explicitly and wait for Ready. Auto follows the app language.

Publication requires build/unit/APK checks and release runtime tests, including synthetic spoken
English commands, rejection tests and bilingual bundled playback. These do not validate your actual
microphone, accent, cabin noise, speakers or physical car controls. The Arabic model is general Arabic.

Package remains com.bydcommandassist.commands. If the new test certificate prevents an upgrade,
uninstall only the older commands-only prototype first; this clears its data and requires permission/
car-link setup again. Matching GPL-3.0 source and generation scripts are attached.

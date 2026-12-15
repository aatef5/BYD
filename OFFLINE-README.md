# BYD COMMAND ASSIST Commands 1.3.3

Offline car commands, English/Arabic recognition and Egyptian command phrases.
Package: com.bydcommandassist.commands. Based on BYD Assistant NG; original home layout/theme retained.
No Qwen model or general AI conversation. Original vehicle registry, restrictions and controller retained.

## Voice and recognition corrections

- Built-in English/Arabic status recordings, generated at build time with Piper neural voices. Android TTS is
  not required. These are short synthetic confirmations; detailed control results remain on screen.
- A short listening chime plays after the model/microphone is prepared. Wait for it before speaking.
- Optional NG Live input uses VOICE_COMMUNICATION with VOICE_RECOGNITION fallback, at 16 kHz first. Keep the current input if it works well.
- MIC input at 48 kHz with software conversion to 16 kHz and a 16 kHz fallback. Optional input choices
  are available in Assistant settings. Android microphone-silencing detection reports shared-input errors.
- English command vocabulary, unknown-word/confidence rejection and proper handling of A C / air conditioning
  and driver's / drivers / driver s window. No fuzzy conversion of arbitrary speech into vehicle commands.
- Voice test, editable command test, recognized text, confidence, microphone levels, route and dispatch
  results in Assistant settings. Speaking status only appears during actual playback and ends afterward.

## First test on the Qin Plus

1. Uninstall the old commands-only prototype if Android reports a signature conflict. This removes its
   local settings/data. The CI test certificate can differ between builds. Install 1.3.3 and restore
   microphone, accessibility and local ADB permissions.
2. In Assistant settings select English for English commands or Arabic for Arabic/Egyptian commands.
   Auto follows the app language; it does not detect the spoken language automatically.
3. Press Test offline voice and check the car's media volume/output. No TTS installation is needed.
4. Test the on-screen microphone first. Wait for the chime, then say Turn on AC or Open driver's window.
5. For the wheel button, turn off the other assistant using the existing Car settings control. A screenshot
   from this Qin Plus showed BYD's own voice assistant enabled on the same trigger. The app does not
   automatically disable it. Enable only the desired edition's accessibility service for this trigger.
6. If voice recognition fails, read Heard, confidence and microphone levels in Assistant settings.
   Try the other microphone inputs. Run a typed command to test the car link independently of recognition.
   A refused/unconfirmed controller result is displayed, never invented as success.

## Build and tests

The commands-only branch builds with GitHub Actions. tools/prepare-offline.ps1 downloads Vosk speech
models; tools/prepare-voice.py generates bundled prompts and independent synthetic spoken-command WAV
fixtures using eSpeak NG and ffmpeg. Voice generation uses piper-tts 1.9.1. Build dependencies/models need internet; runtime recognition,
matching and voice prompts do not. INTERNET permission remains for the original local ADB link and
optional updater. This is not a network sandbox.

Minified-release tests include English spoken audio → Vosk → exact control intent for AC on/off,
driver window open/close and volume. Negated/unrelated requests and silence must not dispatch controls.
English/Arabic model initialization and built-in voice playback are also exercised. APK checks require
all voice clips and reject conversation models/engines. Generated fixtures and prompts are included
in the matching source archive with their generation script.

These synthetic audio tests and cloud Android Automotive checks do not reproduce the Qin Plus mic,
accent, cabin noise, physical speakers or BYD HAL. The Arabic model remains general Arabic, not a
dedicated Egyptian model. Arabic acoustic accuracy and real vehicle controls require head-unit testing.
Only the English small model supports this dynamic vocabulary; the static Arabic model is not given
an unsupported grammar. Universal BYD compatibility is not established.

GPL-3.0 source, LICENSE and NOTICE.md retained. Vosk models use Apache-2.0. Voice-generation attribution
is included in assets/voice/ATTRIBUTION.txt. Keep several GB free for models and installation.

[Release and APK](https://github.com/aatef5/BYD/releases/tag/v1.3.3-car-commands)


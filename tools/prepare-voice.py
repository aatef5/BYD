"""Generate fixed local confirmations and independent spoken-command regression fixtures."""
import json
from pathlib import Path
import subprocess
import tempfile
import wave
import struct

root = Path(__file__).resolve().parent.parent
prompts = {
    'ready': ('Ready. Speak now.', 'جاهز. اتكلم دلوقتي.'),
    'sent': ('Command sent. Check the car and the message on screen.', 'الأمر اتبعت. اتأكد من العربية واقرأ الرسالة على الشاشة.'),
    'not_applied': ('I could not apply the command. Check the message on screen.', 'مقدرتش أنفذ الأمر. اقرأ الرسالة على الشاشة.'),
    'help': ('I did not recognize a supported command. Please try again.', 'مفهمتش أمر واضح للعربية. جرب تاني.'),
    'not_heard': ('I did not hear a clear command. Wait for ready, then speak.', 'مسمعتش أمر واضح. استنى لما أقول جاهز وبعدين اتكلم.'),
    'mic_busy': ('The microphone is busy or silent. Turn off the other voice assistant in Car settings.', 'الميكروفون مش متاح. اقفل المساعد الصوتي التاني من إعدادات العربية.'),
    'voice_test': ('Offline voice is working. This does not need Android text to speech.', 'الصوت شغال بدون إنترنت ومن غير خدمة النطق في أندرويد.'),
}

def synthesize(text, voice, output, speed=155, rate=16000):
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as temporary:
        wav = Path(temporary) / 'speech.wav'
        subprocess.run(['espeak-ng', '-v', voice, '-s', str(speed), '-w', str(wav), text], check=True)
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', str(wav), '-ar', str(rate), '-ac', '1', '-c:a', 'pcm_s16le', str(output)], check=True)
    with wave.open(str(output)) as data:
        frames = data.readframes(data.getnframes())
        samples = struct.unpack('<' + 'h' * (len(frames)//2), frames)
        assert data.getframerate() == rate and data.getnchannels() == 1
        assert max(map(abs, samples)) > 100, f'Silent output: {output}'

for cue, texts in prompts.items():
    for language, text in zip(('en', 'ar'), texts):
        synthesize(text, 'en-us' if language == 'en' else 'ar', root / f'app/src/main/assets/voice/{language}/{cue}.wav')

fixtures = [
    ('ac_on', 'Turn on A C.'),
    ('ac_off', 'Turn off air conditioning.'),
    ('driver_open', "Open driver's window."),
    ('driver_close', "Close the driver's window."),
    ('volume_down', 'Volume down.'),
    ('negated_window', 'Do not open driver window.'),
    ('negated_ac', 'Do not turn on A C.'),
    ('unrelated', 'Tell me a story.'),
]
for name, text in fixtures:
    synthesize(text, 'en-us', root / f'app/src/androidTest/assets/spoken/{name}.wav', 145)
synthesize('Turn on A C.', 'en-us', root / 'app/src/androidTest/assets/spoken/ac_on_48k.wav', 145, 48000)

(root / 'app/src/main/assets/voice/ATTRIBUTION.txt').write_text(
    'Fixed prompts authored for BYD COMMAND ASSIST. Generated at build time with eSpeak NG.\n'
    'https://github.com/espeak-ng/espeak-ng ; no synthesis service or TTS engine is required at runtime.\n'
    + subprocess.check_output(['espeak-ng', '--version'], text=True), encoding='utf8')
print('Prepared audible bilingual prompts and spoken regression fixtures.')

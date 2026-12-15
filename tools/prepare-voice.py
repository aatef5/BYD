"""Generate fixed local confirmations and independent spoken-command regression fixtures."""
import json
from pathlib import Path
import subprocess
import tempfile
import wave
import struct
import math
import urllib.request
import sys
from piper_tts import PiperVoice

root = Path(__file__).resolve().parent.parent
prompts = {
    'sent': ('Command sent. Please check the car.', 'بعت الأمر. اتأكد من العربية.'),
    'not_applied': ('I could not apply the command. Check the message on screen.', 'مقدرتش أنفذ الأمر. اقرأ الرسالة على الشاشة.'),
    'help': ('I did not recognize a supported command. Please try again.', 'مفهمتش أمر واضح للعربية. جرب تاني.'),
    'not_heard': ('Please try again after the chime.', 'مسمعتش كويس. اتكلم بعد النغمة.'),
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

revision = '58a8b9408e89ae616f72cdef2df05ebce43aa58d'
voices = {'en': 'en/en_US/ljspeech/high/en_US-ljspeech-high', 'ar': 'ar/ar_JO/kareem/medium/ar_JO-kareem-medium'}
cache = root / '.offline-cache/neural-voice'
cache.mkdir(parents=True, exist_ok=True)
for language, model in voices.items():
    base = f'https://huggingface.co/rhasspy/piper-voices/resolve/{revision}/{model}'
    path = cache / (model.split('/')[-1] + '.onnx')
    for suffix in ('', '.json'):
        target = Path(str(path) + suffix)
        if not target.exists(): urllib.request.urlretrieve(base + '.onnx' + suffix, target)
    voice = PiperVoice.load(str(path))
    for cue, texts in prompts.items():
        output = root / f'app/src/main/assets/voice/{language}/{cue}.wav'
        output.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory() as temporary:
            wav = Path(temporary) / 'neural.wav'
            with wave.open(str(wav), 'wb') as stream:
                voice.synthesize_wav(texts[0 if language == 'en' else 1], stream)
            subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', str(wav), '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', str(output)], check=True)
    # Awaited by the player before opening capture: no spoken greeting and no mic overlap.
    output = root / f'app/src/main/assets/voice/{language}/ready.wav'
    samples = []
    for frequency, duration in ((659.25, .11), (987.77, .19)):
        count = int(16000 * duration)
        samples += [int(8500 * math.sin(2 * math.pi * frequency * i / 16000) * min(1, i / 160, (count - i) / 160)) for i in range(count)]
    with wave.open(str(output), 'wb') as wav:
        wav.setnchannels(1); wav.setsampwidth(2); wav.setframerate(16000)
        wav.writeframes(struct.pack('<' + 'h' * len(samples), *samples))
    card = f'https://huggingface.co/rhasspy/piper-voices/raw/{revision}/{model.rsplit("/", 1)[0]}/MODEL_CARD'
    urllib.request.urlretrieve(card, root / f'app/src/main/assets/voice/{language}/MODEL_CARD.txt')
    if language == 'ar':
        for name, text in [('ar_ac', 'شغل التكييف'), ('ar_window', 'افتح شباك السواق'), ('ar_volume', 'وطي الصوت')]:
            output = root / f'app/src/androidTest/assets/spoken/{name}.wav'
            output.parent.mkdir(parents=True, exist_ok=True)
            with tempfile.TemporaryDirectory() as temporary:
                wav = Path(temporary) / 'arabic.wav'
                with wave.open(str(wav), 'wb') as stream: voice.synthesize_wav(text, stream)
                subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', str(wav), '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', str(output)], check=True)

fixtures = [
    ('ac_on', 'Turn on A C.'),
    ('ac_off', 'Turn off air conditioning.'),
    ('driver_open', "Open driver's window."),
    ('driver_close', "Close the driver's window."),
    ('volume_down', 'Volume down.'),
    ('negated_window', 'Do not open driver window.'),
    ('negated_ac', 'Do not turn on A C.'),
    ('unrelated', 'Tell me a story.'),
    ('natural_ac', 'Could you please switch on the air conditioning?'),
    ('natural_window', 'Can you roll down the driver window for me?'),
    ('natural_volume', 'Please lower the volume.'),
]
for name, text in fixtures:
    synthesize(text, 'en-us', root / f'app/src/androidTest/assets/spoken/{name}.wav', 145)
synthesize('Turn on A C.', 'en-us', root / 'app/src/androidTest/assets/spoken/ac_on_48k.wav', 145, 48000)

subprocess.run([sys.executable, str(root / 'tools/prepare-egyptian.py')], check=True)
(root / 'app/src/main/assets/voice/ATTRIBUTION.txt').write_text(
    'Fixed prompts authored for BYD COMMAND ASSIST. Generated at build time with Piper 1.9.1 (GPL-3.0).\n'
    'https://github.com/OHF-Voice/piper1-gpl ; only generated WAV files are included in the APK.\n'
    f'Voice source: https://huggingface.co/rhasspy/piper-voices/tree/{revision} (repository MIT metadata; individual model cards attached).\n'
    'English: LJSpeech (public-domain dataset). Egyptian Arabic: KemeTone, Apache-2.0, built on Kokoro/Nabra.\n'
    'https://huggingface.co/Rabe3/kemetone/tree/9d65fab8cd71bc31a248e53bd18fe94941753aa6\n'
    'Kareem ar_JO is used only for independent Arabic recognition regression fixtures, not production speech.\n'
    'Readiness tone uses the original NG listening frequencies. Recognition fixtures use independent eSpeak NG synthesis.\n', encoding='utf8')
print('Prepared audible bilingual prompts and spoken regression fixtures.')

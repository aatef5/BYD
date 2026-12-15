"""Fast host diagnostic only; Android release tests remain the publication gate."""
import json, math, struct, wave
from pathlib import Path
from vosk import Model, KaldiRecognizer

root = Path(__file__).resolve().parent.parent
small = ['zero','one','two','three','four','five','six','seven','eight','nine','ten','eleven','twelve','thirteen','fourteen','fifteen','sixteen','seventeen','eighteen','nineteen']
def number(n):
    return small[n] if n < 20 else ('twenty' if n < 30 else 'thirty') + ('' if n % 10 == 0 else ' ' + small[n % 10])
phrases = ['[unk]', 'cancel', 'stop listening', 'tell me a story', 'what time is it']
for ac in ['a c', 'ac', 'air conditioning', 'air conditioner']:
    for on in ['on', 'off']:
        phrases += [f'turn {on} {ac}', f'turn {on} the {ac}', f'turn the {ac} {on}', f'do not turn {on} {ac}', f"don't turn {on} the {ac}"]
for side in ['driver','drivers','driver s','passenger','passengers','passenger s']:
    for verb in ['open', 'close']:
        for article in ['', 'the ']:
            phrases += [f'{verb} {article}{side} window', f'do not {verb} {article}{side} window', f"don't {verb} {article}{side} window"]
phrases += ['volume down','volume up','play music','pause music','next track','previous track','open maps','open navigation','open youtube','open spotify']
for command in json.loads((root/'app/src/main/resources/vehicle_commands.json').read_text()):
    labels = [command.get('label'), command.get('displayName')]
    p = command.get('parameter', {})
    for label in filter(None, labels):
        label = label.lower().replace('a/c','a c')
        if p.get('type') == 'fixedEnum':
            for key in p.get('options', {}):
                key = key.lower()
                if key in ['on','off']: phrases += [f'turn {key} {label}']
                if key in ['open','close']: phrases += [f'{key} {label}']
        elif p.get('type') == 'range':
            phrases += [f'set {label} to {number(n)}' for n in range(max(0,p.get('min',0)), min(39,p.get('max',39))+1)]

model = Model(str(root/'app/src/main/assets/model-en'))
natural = []
for side in ['driver', 'drivers', 'passenger', 'passengers']:
    for verb in ['roll down', 'roll up', 'lower', 'raise']: natural += [f'{verb} the {side} window']
for ac in ['a c', 'air conditioning']:
    for state in ['on', 'off']: natural += [f'switch {state} the {ac}', f'switch the {ac} {state}']
natural += ['lower the volume','reduce the volume','turn down the volume','raise the volume','increase the volume','turn up the volume']
phrases += natural
for request in list(phrases):
    if '[unk]' in request or request.startswith(('do not', "don't")): continue
    phrases += [f'{prefix} {request}' for prefix in ['please','can you','could you','could you please']]
    phrases += [f'{request} please', f'{request} for me']
grammar = json.dumps(list(dict.fromkeys(phrases)))
results = []
for name in ['ac_on','ac_off','driver_open','driver_close','volume_down','negated_window','negated_ac','unrelated','natural_ac','natural_window','natural_volume']:
    with wave.open(str(root/f'app/src/androidTest/assets/spoken/{name}.wav')) as wav:
        pcm = wav.readframes(wav.getnframes())
    for padding in [0, 200, 500]:
        recognizer = KaldiRecognizer(model, 16000, grammar)
        recognizer.SetWords(True)
        audio = b'\0' * (padding * 32) + pcm + b'\0' * 16000
        chunks = []
        for i in range(0,len(audio),3200):
            if recognizer.AcceptWaveform(audio[i:i+3200]): chunks.append(json.loads(recognizer.Result()))
        chunks.append(json.loads(recognizer.FinalResult()))
        text = ' '.join(c.get('text','') for c in chunks).strip()
        words = [w for c in chunks for w in c.get('result',[])]
        unknown = []
        for word in words:
            if word.get('word') == '[unk]':
                segment = audio[int(word['start']*16000)*2:int(word['end']*16000)*2]
                samples = struct.unpack('<'+'h'*(len(segment)//2),segment)
                unknown.append(dict(word, rms=math.sqrt(sum(x*x for x in samples)/max(1,len(samples)))))
        row = dict(fixture=name, padding_ms=padding, text=text, words=words, unknown=unknown)
        results.append(row)
        print(json.dumps(row), flush=True)
arabic = Model(str(root/'app/src/main/assets/model-ar'))
for name in ['ar_ac', 'ar_window', 'ar_volume', 'egy_ac', 'egy_window', 'egy_volume']:
    with wave.open(str(root/f'app/src/androidTest/assets/spoken/{name}.wav')) as wav: pcm = wav.readframes(wav.getnframes())
    recognizer = KaldiRecognizer(arabic, 16000)
    recognizer.SetWords(True)
    recognizer.AcceptWaveform(b'\0' * 16000 + pcm + b'\0' * 16000)
    row = dict(fixture=name, result=json.loads(recognizer.FinalResult()))
    results.append(row); print(json.dumps(row, ensure_ascii=False), flush=True)
(root/'acoustic-probe.json').write_text(json.dumps(results,indent=2,ensure_ascii=False))

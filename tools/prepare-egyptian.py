"""Build-time Egyptian speech; only short recordings, not model/runtime, enter the APK."""
from pathlib import Path
import sys
import subprocess
import tempfile
from huggingface_hub import snapshot_download
import torch
import soundfile as sf

root = Path(__file__).resolve().parent.parent
revision = '9d65fab8cd71bc31a248e53bd18fe94941753aa6'
directory = snapshot_download('Rabe3/kemetone', revision=revision,
    allow_patterns=['config.json', 'kemetone.pth', 'voices/kemetone.pt', 'kemetone/**', 'README.md'],
    local_dir=str(root / '.offline-cache/kemetone'))
sys.path.insert(0, directory)
from kokoro import KModel
from kemetone import EgyptianG2P

torch.set_num_threads(2)
model = KModel(repo_id='Rabe3/kemetone', config=str(Path(directory) / 'config.json'),
    model=str(Path(directory) / 'kemetone.pth')).eval()
voice = torch.load(Path(directory) / 'voices/kemetone.pt', map_location='cpu', weights_only=True)
g2p = EgyptianG2P()
prompts = {
    'sent': 'بَعَتّ الْأَمْر. اِتْأَكِّد مِن الْعَرَبِيَّة.',
    'not_applied': 'مِقْدِرْتِش أَنَفِّذ الْأَمْر. بُصّ عَلَى الرِّسَالَة عَلَى الشَّاشَة.',
    'help': 'مِفْهِمْتِش أَمْر وَاضِح. جَرَّب تَانِي.',
    'not_heard': 'مِسْمِعْتِش كُوَيِّس. اِتْكَلِّم بَعْد النَّغْمَة.',
    'mic_busy': 'الْمَايْك مِش مُتَاح. اِقْفِل الْمُسَاعِد التَّانِي مِن الْإِعْدَادَات.',
    'voice_test': 'أَنَا مُسَاعِدَك. الصُّوت الْمَصْرِي شَغَّال مِن غِير إِنْتِرْنِت.',
}
for cue, text in prompts.items():
    phonemes = g2p(text)
    assert 0 < len(phonemes) <= 510
    with torch.no_grad(): audio = model(phonemes, voice[len(phonemes) - 1])
    with tempfile.TemporaryDirectory() as temporary:
        path = Path(temporary) / 'egyptian.wav'
        sf.write(path, audio.cpu().numpy(), 24000)
        target = root / f'app/src/main/assets/voice/ar/{cue}.wav'
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', str(path), '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le', str(target)], check=True)
    print(f'Egyptian synthetic speech: {cue}, {len(audio)/24000:.2f}s', flush=True)
for name, text in [('egy_window', 'اِفْتَح شُبَّاك السَّوَّاق'), ('egy_ac', 'شَغِّل التَّكْيِيف'), ('egy_volume', 'وَطِّي الصُّوت')]:
    phonemes = g2p(text)
    with torch.no_grad(): audio = model(phonemes, voice[len(phonemes) - 1])
    with tempfile.TemporaryDirectory() as temporary:
        path = Path(temporary) / 'command.wav'
        sf.write(path, audio.cpu().numpy(), 24000)
        subprocess.run(['ffmpeg', '-loglevel', 'error', '-y', '-i', str(path), '-ar', '16000', '-ac', '1', '-c:a', 'pcm_s16le',
            str(root / f'app/src/androidTest/assets/spoken/{name}.wav')], check=True)
(root / 'app/src/main/assets/voice/ar/MODEL_CARD.txt').write_text(
    f'Synthetic Egyptian (Cairene) female voice: KemeTone, Apache-2.0.\nhttps://huggingface.co/Rabe3/kemetone/tree/{revision}\n\n'
    + (Path(directory) / 'README.md').read_text(), encoding='utf8')

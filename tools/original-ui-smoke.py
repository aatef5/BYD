"""Run the community cockpit and test the minified offline app on AAOS; no real BYD HAL."""
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

OUT = Path('emulator-report')
OUT.mkdir(exist_ok=True)
PKG = 'com.bydcommandassist.commands'
results = []

def adb(*args, check=True, binary=False, timeout=600):
    result = subprocess.run(['adb', *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            timeout=timeout, text=not binary)
    if check and result.returncode:
        raise RuntimeError(str(result.stdout))
    return result.stdout

def nodes():
    adb('shell', 'uiautomator', 'dump', '/sdcard/window.xml', check=False)
    xml = adb('shell', 'cat', '/sdcard/window.xml', check=False)
    start = xml.find('<?xml')
    if start < 0:
        start = xml.find('<hierarchy')
    return list(ET.fromstring(xml[start:]).iter('node')), xml

def find(label):
    entries, _ = nodes()
    for node in entries:
        values = [node.attrib.get('text', ''), node.attrib.get('content-desc', '')]
        if any(value.casefold() == label.casefold() for value in values):
            return node
    return None

def click(node):
    x1, y1, x2, y2 = map(int, re.findall(r'\d+', node.attrib['bounds']))
    adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))
    time.sleep(1)

def capture(stage):
    (OUT/f'{stage}.png').write_bytes(adb('exec-out', 'screencap', '-p', binary=True))
    _, xml = nodes()
    (OUT/f'{stage}.xml').write_text(xml)
    (OUT/f'{stage}-crash.txt').write_text(adb('logcat', '-b', 'crash', '-d', '-v', 'threadtime', check=False))
    alive = bool(adb('shell', 'pidof', PKG, check=False).strip())
    results.append({'stage': stage, 'assistant_process_alive': alive})

try:
    current = adb('shell', 'am', 'get-current-user').strip()
    (OUT/'device-properties.txt').write_text(adb('shell', 'getprop'))
    for folder in ('simulator', 'assistant', 'tests'):
        apk = next(Path(f'test-apk/{folder}').glob('*.apk'))
        response = adb('install', '--user', current, '-r', str(apk), check=False)
        (OUT/f'install-{folder}.txt').write_text(response)
        if 'Success' not in response:
            raise RuntimeError(response)
    adb('shell', 'am', 'start', '--user', current, '-W', '-n', 'com.byd.dilinksim/.IviActivity')
    time.sleep(4)
    (OUT/'00-dilink-cockpit.png').write_bytes(adb('exec-out', 'screencap', '-p', binary=True))
    adb('shell', 'pm', 'grant', '--user', current, PKG, 'android.permission.RECORD_AUDIO', check=False)
    adb('shell', 'am', 'start', '--user', current, '-W', '-n', f'{PKG}/com.bydassistantng.ui.MainActivity')
    time.sleep(4)
    capture('01-original-onboarding')
    for _ in range(8):
        start = find('Get started')
        if start is not None:
            click(start)
            break
        skip = find('Skip for now')
        onward = find('Next')
        selected = skip if skip is not None else onward
        if selected is None:
            break
        click(selected)
    time.sleep(3)
    capture('02-original-home')
    microphone = find('Talk')
    if microphone is None:
        raise RuntimeError('Original microphone control was not visible')
    click(microphone)
    time.sleep(7)
    capture('03-offline-microphone-loading')
    time.sleep(30)
    capture('04-offline-microphone-finished')
    settings = find('Settings')
    if settings is None:
        raise RuntimeError('Original settings control was not visible')
    click(settings)
    time.sleep(3)
    capture('05-original-settings')
    if not all(item['assistant_process_alive'] for item in results):
        raise RuntimeError('The assistant process exited during a UI check')
    adb('shell', 'am', 'force-stop', '--user', current, PKG)
    test = adb('shell', 'am', 'instrument', '--user', current, '-w', '-r',
               'com.bydcommandassist.commands.test/androidx.test.runner.AndroidJUnitRunner', check=False)
    (OUT/'native-release-tests.txt').write_text(test)
    print(test, flush=True)
    if 'OK (' not in test or 'FAILURES!!!' in test or 'INSTRUMENTATION_FAILED' in test:
        raise RuntimeError('Release instrumentation did not pass; inspect native-release-tests.txt')
except Exception as error:
    (OUT/'failure.txt').write_text(str(error))
    print(f'REGRESSION FAILURE: {error}', flush=True)
    raise
finally:
    (OUT/'results.json').write_text(json.dumps(results, indent=2))
    (OUT/'full-logcat.txt').write_text(adb('logcat', '-d', '-v', 'threadtime', check=False))

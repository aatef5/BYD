"""Exercise the published release and retain observed crash evidence, without car writes."""
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

OUT = Path('emulator-report')
OUT.mkdir(exist_ok=True)
PKG = 'com.bydcommandassist'
ACTIVITY = 'com.bydassistantng.offline.OfflineActivity'
results = []

def adb(*args, check=True, binary=False):
    result = subprocess.run(['adb', *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            timeout=180, text=not binary)
    if check and result.returncode:
        raise RuntimeError(str(result.stdout))
    return result.stdout

def alive():
    return bool(adb('shell', 'pidof', PKG, check=False).strip())

def evidence(name):
    (OUT / f'{name}-screen.png').write_bytes(adb('exec-out', 'screencap', '-p', binary=True))
    adb('shell', 'uiautomator', 'dump', '/sdcard/assistant-window.xml', check=False)
    xml = adb('shell', 'cat', '/sdcard/assistant-window.xml', check=False)
    (OUT / f'{name}-ui.xml').write_text(xml)
    (OUT / f'{name}-crash.txt').write_text(adb('logcat', '-b', 'crash', '-d', '-v', 'threadtime', check=False))
    (OUT / f'{name}-logcat.txt').write_text(adb('logcat', '-d', '-v', 'threadtime', check=False))
    results.append({'stage': name, 'process_alive': alive()})
    (OUT / 'results.json').write_text(json.dumps(results, indent=2))

def nodes():
    adb('shell', 'uiautomator', 'dump', '/sdcard/assistant-window.xml', check=False)
    text = adb('shell', 'cat', '/sdcard/assistant-window.xml', check=False)
    start = text.find('<?xml')
    if start < 0:
        start = text.find('<hierarchy')
    return list(ET.fromstring(text[start:]).iter('node'))

def tap(node):
    coordinates = list(map(int, re.findall(r'\d+', node.attrib['bounds'])))
    x1, y1, x2, y2 = coordinates
    adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))

def button(prefix):
    for node in nodes():
        if node.attrib.get('text', '').casefold().startswith(prefix.casefold()):
            tap(node)
            return
    raise RuntimeError(f'Button not visible: {prefix}')

def start():
    adb('shell', 'am', 'force-stop', PKG)
    response = adb('shell', 'am', 'start', '-W', '-n', f'{PKG}/{ACTIVITY}', check=False)
    print(response, flush=True)
    time.sleep(4)

def send(text):
    field = next(n for n in nodes() if n.attrib.get('class') == 'android.widget.EditText')
    tap(field)
    adb('shell', 'input', 'text', text.replace(' ', '%s'))
    adb('shell', 'input', 'keyevent', '111')
    button('Send')

try:
    adb('shell', 'wm', 'size', '1920x1080')
    adb('shell', 'wm', 'density', '160')
    (OUT / 'device-properties.txt').write_text(adb('shell', 'getprop'))
    installed = adb('install', '--user', '0', '-r', 'test-apk/assistant.apk', check=False)
    (OUT / 'install.txt').write_text(installed)
    if 'Success' not in installed:
        raise RuntimeError(f'APK installation failed: {installed}')
    adb('shell', 'pm', 'grant', PKG, 'android.permission.RECORD_AUDIO', check=False)
    start()
    evidence('01-launch')
    if alive():
        button('Car commands')
        time.sleep(2)
        evidence('02-catalog')
        adb('shell', 'input', 'keyevent', '4')
    start()
    if alive():
        send('volume down')
        time.sleep(3)
        evidence('03-volume-command')
    start()
    if alive():
        send('hello')
        time.sleep(50)
        evidence('04-local-conversation')
    start()
    if alive():
        button('Speak')
        time.sleep(25)
        evidence('05-microphone')
except Exception as exc:
    (OUT / 'harness-error.txt').write_text(str(exc))
    print(f'Diagnostic harness stopped: {exc}', flush=True)
    try:
        evidence('99-final')
    except Exception:
        pass
finally:
    (OUT / 'results.json').write_text(json.dumps(results, indent=2))
    print(json.dumps(results, indent=2), flush=True)

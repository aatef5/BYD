$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = Split-Path -Parent $PSScriptRoot
$apk = Get-ChildItem (Join-Path $root 'app/build/outputs/apk/release') -Filter '*.apk' | Select-Object -First 1
if (!$apk) { throw 'No APK built' }
$archive = [IO.Compression.ZipFile]::OpenRead($apk.FullName)
try {
    $names = $archive.Entries.FullName
    foreach ($required in @('lib/arm64-v8a/libvosk.so',
        'assets/model-ar/am/final.mdl', 'assets/model-en/am/final.mdl',
        'assets/licenses/ATTRIBUTION.txt')) {
        if ($names -notcontains $required) { throw "APK missing required component: $required" }
    }
    if ($names | Where-Object { $_ -match '(?i)\.gguf$|libcommand_llm\.so$|^assets/chat/' }) {
        throw 'Commands-only APK unexpectedly includes a conversation model or engine'
    }
    foreach ($language in @('en', 'ar')) {
        foreach ($cue in @('ready','sent','not_applied','help','not_heard','mic_busy','voice_test')) {
            if ($names -notcontains "assets/voice/$language/$cue.wav") { throw "Bundled voice missing: $language/$cue" }
        }
    }
    Write-Host "Verified bundled engines and models in $($apk.Name)"
} finally { $archive.Dispose() }

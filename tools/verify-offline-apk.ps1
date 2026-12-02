$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$root = Split-Path -Parent $PSScriptRoot
$apk = Get-ChildItem (Join-Path $root 'app/build/outputs/apk/release') -Filter '*.apk' | Select-Object -First 1
if (!$apk) { throw 'No APK built' }
$archive = [IO.Compression.ZipFile]::OpenRead($apk.FullName)
try {
    $names = $archive.Entries.FullName
    foreach ($required in @('lib/arm64-v8a/libcommand_llm.so', 'lib/arm64-v8a/libvosk.so',
        'assets/chat/model.gguf', 'assets/model-ar/am/final.mdl', 'assets/model-en/am/final.mdl',
        'assets/licenses/ATTRIBUTION.txt')) {
        if ($names -notcontains $required) { throw "APK missing required component: $required" }
    }
    Write-Host "Verified bundled engines and models in $($apk.Name)"
} finally { $archive.Dispose() }

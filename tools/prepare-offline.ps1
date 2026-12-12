$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$assets = Join-Path $root 'app/src/main/assets'
$cache = Join-Path $root '.offline-cache'
New-Item -ItemType Directory -Force $assets, $cache | Out-Null

function Fetch([string]$url, [string]$path) {
    if (!(Test-Path -LiteralPath $path)) {
        $part = "$path.part"
        Invoke-WebRequest -Uri $url -OutFile $part
        Move-Item -LiteralPath $part -Destination $path -Force
    }
}

function Speech([string]$name, [string]$tag) {
    $destination = Join-Path $assets "model-$tag"
    if (Test-Path -LiteralPath (Join-Path $destination 'am/final.mdl')) { return }
    $archive = Join-Path $cache "$name.zip"
    Fetch "https://alphacephei.com/vosk/models/$name.zip" $archive
    Expand-Archive -LiteralPath $archive -DestinationPath $cache -Force
    Copy-Item -LiteralPath (Join-Path $cache $name) -Destination $destination -Recurse -Force
    if (!(Test-Path -LiteralPath (Join-Path $destination 'am/final.mdl'))) { throw "Invalid speech model: $name" }
}

Speech 'vosk-model-small-en-us-0.15' 'en'
Speech 'vosk-model-ar-mgb2-0.4' 'ar'

$licenses = Join-Path $assets 'licenses'
New-Item -ItemType Directory -Force $licenses | Out-Null
Fetch 'https://www.apache.org/licenses/LICENSE-2.0.txt' (Join-Path $licenses 'models-Apache-2.0.txt')
@'
Speech: Vosk English small 0.15 and Arabic MGB2 0.4, alphacephei.com/vosk/models, Apache-2.0.
App fork: BYD Assistant NG by 3freet and contributors, GPL-3.0. See root LICENSE and NOTICE.md.
The Arabic recognition model was not trained specifically for Egyptian dialect. Vehicle and dialect testing remain required.
'@ | Set-Content -LiteralPath (Join-Path $licenses 'ATTRIBUTION.txt') -Encoding utf8
Write-Host 'Offline English/Arabic command speech models prepared. No conversation model included.'

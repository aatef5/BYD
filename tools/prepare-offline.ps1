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

$revision = '9217f5db79a29953eb74d5343926648285ec7e67'
$filename = 'qwen2.5-0.5b-instruct-q4_k_m.gguf'
$chat = Join-Path $assets 'chat'
New-Item -ItemType Directory -Force $chat | Out-Null
$metadata = Invoke-RestMethod "https://huggingface.co/api/models/Qwen/Qwen2.5-0.5B-Instruct-GGUF/revision/${revision}?blobs=true"
$entry = $metadata.siblings | Where-Object { $_.rfilename -eq $filename }
if (!$entry.lfs.sha256) { throw 'No authoritative model checksum returned by Hugging Face.' }
$model = Join-Path $chat 'model.gguf'
Fetch "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/$revision/$filename" $model
if ((Get-FileHash -LiteralPath $model -Algorithm SHA256).Hash.ToLowerInvariant() -ne $entry.lfs.sha256) {
    throw 'GGUF model checksum mismatch. Remove the downloaded model file and rerun preparation.'
}

$native = Join-Path $root 'app/src/main/cpp/llama.cpp'
if (!(Test-Path -LiteralPath (Join-Path $native 'include/llama.h'))) {
    & git clone --depth 1 --branch b5046 https://github.com/ggml-org/llama.cpp.git $native
    if ($LASTEXITCODE -ne 0) { throw 'llama.cpp checkout failed' }
}
$commit = & git -C $native rev-parse HEAD
if ($commit -ne '74d4f5b041ad837153b0e90fc864b8290e01d8d5') { throw 'Unexpected llama.cpp revision' }

$licenses = Join-Path $assets 'licenses'
New-Item -ItemType Directory -Force $licenses | Out-Null
Copy-Item -LiteralPath (Join-Path $native 'LICENSE') -Destination (Join-Path $licenses 'llama-MIT.txt') -Force
Fetch 'https://www.apache.org/licenses/LICENSE-2.0.txt' (Join-Path $licenses 'models-Apache-2.0.txt')
@'
Speech: Vosk English small 0.15 and Arabic MGB2 0.4, alphacephei.com/vosk/models, Apache-2.0.
Conversation: Qwen2.5-0.5B-Instruct Q4_K_M, Qwen on Hugging Face, Apache-2.0.
Inference: llama.cpp b5046, ggml-org, MIT.
App fork: BYD Assistant NG by 3freet and contributors, GPL-3.0. See root LICENSE and NOTICE.md.
The Arabic recognition model was not trained specifically for Egyptian dialect. Vehicle and dialect testing remain required.
'@ | Set-Content -LiteralPath (Join-Path $licenses 'ATTRIBUTION.txt') -Encoding utf8
Write-Host 'Offline models and native engine prepared. Models will be packaged in the APK.'

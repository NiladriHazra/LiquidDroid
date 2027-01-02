# Optional CC0 photograph for the hosted Windows proof. A failed request can
# leave bytes behind. Only validate and return a completed transfer.
param([Parameter(Mandatory=$true)][string]$Folder)
$ErrorActionPreference = 'Stop'
$candidate = Join-Path $Folder ("liquiddroid-coffee-$([guid]::NewGuid()).png")
try {
    Invoke-WebRequest -Uri 'https://raw.githubusercontent.com/scikit-image/scikit-image/v0.24.0/skimage/data/coffee.png' -OutFile $candidate -TimeoutSec 20
} catch {
    Remove-Item -LiteralPath $candidate -Force -ErrorAction SilentlyContinue
    Write-Warning 'The optional photographic fixture could not be downloaded.'
    return
}
if ((Get-FileHash -LiteralPath $candidate -Algorithm SHA256).Hash -ne 'cc02f8ca188b167c775a7101b5d767d1e71792cf762c33d6fa15a4599b5a8de7') {
    throw 'Photographic fixture checksum mismatch'
}
$candidate

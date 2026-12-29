$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
$python = ".venv\Scripts\python.exe"

if (-not (Test-Path .venv)) {
    python -m venv .venv
    & $python -m pip install -r requirements.txt
}

# localhost is slow on Windows, so the services call each other on 127.0.0.1
$env:CATALOG_URL = "http://127.0.0.1:8001"
$env:ORDERING_URL = "http://127.0.0.1:8002"
$env:DELIVERY_URL = "http://127.0.0.1:8003"

$catalog = Start-Process $python "-m uvicorn foodflow_catalog.main:app --port 8001" -PassThru
$ordering = Start-Process $python "-m uvicorn foodflow_ordering.main:app --port 8002" -PassThru
$delivery = Start-Process $python "-m uvicorn foodflow_delivery.main:app --port 8003" -PassThru

try {
    Start-Sleep 5
    & $python -m foodflow_client.main
}
finally {
    Stop-Process -Id $catalog.Id, $ordering.Id, $delivery.Id -ErrorAction SilentlyContinue
}

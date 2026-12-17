$ErrorActionPreference = "Stop"
$ComposeFile = Join-Path $PSScriptRoot "..\infra\dynamodb\docker-compose.yml"
$DataDir = Join-Path $PSScriptRoot "..\.local-data\dynamodb"

if (-not (Test-Path $DataDir)) {
    New-Item -ItemType Directory -Path $DataDir -Force | Out-Null
}

$Running = docker ps --filter "name=^jansignal-dynamodb-local$" --filter "status=running" --format "{{.Names}}"
if ($Running -eq "jansignal-dynamodb-local") {
    Write-Host "DynamoDB Local (jansignal-dynamodb-local) is already running on http://localhost:8000."
    exit 0
}

docker compose -f $ComposeFile up -d
if ($LASTEXITCODE -ne 0) {
    throw "Failed to start DynamoDB Local."
}
Write-Host "DynamoDB Local started on http://127.0.0.1:8000."

$ErrorActionPreference = "Stop"
$ComposeFile = Join-Path $PSScriptRoot "..\infra\dynamodb\docker-compose.yml"

docker compose -f $ComposeFile stop
if ($LASTEXITCODE -ne 0) {
    throw "Failed to stop DynamoDB Local."
}
Write-Host "DynamoDB Local stopped (persistent data preserved)."

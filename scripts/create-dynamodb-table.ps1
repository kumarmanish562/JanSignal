$ErrorActionPreference = "Stop"

$Endpoint = "http://localhost:8000"
$TableName = "jansignal-local-core"
$SchemaFile = Join-Path $PSScriptRoot "..\infra\dynamodb\table-schema.json"

$env:AWS_ACCESS_KEY_ID = "jansignallocalkey"
$env:AWS_SECRET_ACCESS_KEY = "jansignallocalsecret"
$env:AWS_DEFAULT_REGION = "ap-south-1"
Remove-Item Env:AWS_SESSION_TOKEN -ErrorAction SilentlyContinue
Remove-Item Env:AWS_PROFILE -ErrorAction SilentlyContinue

if ($Endpoint -ne "http://localhost:8000" -and $Endpoint -ne "http://127.0.0.1:8000") {
    throw "Refusing to run against non-local endpoint: $Endpoint"
}

$Existing = aws dynamodb list-tables --endpoint-url $Endpoint --region ap-south-1 --output json | ConvertFrom-Json
if ($Existing.TableNames -contains $TableName) {
    Write-Host "Table '$TableName' already exists. Verifying schema..."
    $Desc = aws dynamodb describe-table --table-name $TableName --endpoint-url $Endpoint --region ap-south-1 --output json | ConvertFrom-Json
    $GsiNames = $Desc.Table.GlobalSecondaryIndexes | ForEach-Object { $_.IndexName }
    if ($GsiNames -notcontains "GSI1" -or $GsiNames -notcontains "GSI2") {
        throw "Existing table '$TableName' is missing GSI1 or GSI2."
    }
    Write-Host "Table '$TableName' schema verified (ACTIVE)."
    exit 0
}

Write-Host "Creating table '$TableName'..."
aws dynamodb create-table --cli-input-json "file://$SchemaFile" --endpoint-url $Endpoint --region ap-south-1 | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw "CreateTable failed."
}

$MaxAttempts = 15
for ($i = 1; $i -le $MaxAttempts; $i++) {
    $Desc = aws dynamodb describe-table --table-name $TableName --endpoint-url $Endpoint --region ap-south-1 --output json | ConvertFrom-Json
    if ($Desc.Table.TableStatus -eq "ACTIVE") {
        Write-Host "Table '$TableName' is ACTIVE."
        exit 0
    }
    Start-Sleep -Seconds 1
}
throw "Timed out waiting for table '$TableName' to become ACTIVE."

param(
    [string]$Subject = "61e3ed4a-6051-7077-a514-632b85be5516",
    [string]$Issuer = "https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu",
    [string]$TenantId = "ten-dev-01",
    [string]$EndpointUrl = "http://localhost:8000",
    [string]$TableName = "jansignal-local-core"
)

$ErrorActionPreference = "Stop"

$env:AWS_ACCESS_KEY_ID = "jansignallocalkey"
$env:AWS_SECRET_ACCESS_KEY = "jansignallocalsecret"
$env:AWS_DEFAULT_REGION = "ap-south-1"

$now = [DateTime]::UtcNow.ToString("yyyy-MM-ddTHH:mm:ss.fffZ")

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Put-ItemIfNotExists([hashtable]$Item) {
    $json = $Item | ConvertTo-Json -Depth 6 -Compress
    $tmp = [System.IO.Path]::GetTempFileName()
    try {
        [System.IO.File]::WriteAllText($tmp, $json, $utf8NoBom)
        $prevPref = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        $output = aws dynamodb put-item `
            --table-name $TableName `
            --endpoint-url $EndpointUrl `
            --item "file://$tmp" `
            --condition-expression "attribute_not_exists(PK)" 2>&1 | Out-String
        $code = $LASTEXITCODE
        $ErrorActionPreference = $prevPref
        if ($code -eq 0) {
            return "CREATED"
        }
        if ($output -match "ConditionalCheckFailedException") {
            return "ALREADY_EXISTS"
        }
        throw "aws dynamodb put-item failed (exit $code): $output"
    } finally {
        Remove-Item -Path $tmp -ErrorAction SilentlyContinue
    }
}

$tenantItem = @{
    PK        = @{ S = "TENANT#$TenantId" }
    SK        = @{ S = "META" }
    tenantId  = @{ S = $TenantId }
    name      = @{ S = "JanSignal Dev Workspace" }
    status    = @{ S = "ACTIVE" }
    revision  = @{ N = "1" }
    createdAt = @{ S = $now }
    updatedAt = @{ S = $now }
}

$venue1Item = @{
    PK                 = @{ S = "TENANT#$TenantId" }
    SK                 = @{ S = "VENUE#ven-dev-rail-01" }
    tenantId           = @{ S = $TenantId }
    venueId            = @{ S = "ven-dev-rail-01" }
    name               = @{ S = "Simulated Central Railway Hub" }
    domainType         = @{ S = "RAILWAY" }
    timezone           = @{ S = "Asia/Kolkata" }
    defaultLanguage    = @{ S = "en" }
    supportedLanguages = @{ L = @(@{ S = "en" }, @{ S = "hi" }) }
    qrOrSlug           = @{ S = "dev-rail-hub" }
    status             = @{ S = "ACTIVE" }
    revision           = @{ N = "1" }
    createdAt          = @{ S = $now }
    updatedAt          = @{ S = $now }
}

$venue1QrLookup = @{
    PK       = @{ S = "PUBVENUE#dev-rail-hub" }
    SK       = @{ S = "META" }
    tenantId = @{ S = $TenantId }
    venueId  = @{ S = "ven-dev-rail-01" }
    qrOrSlug = @{ S = "dev-rail-hub" }
    status   = @{ S = "ACTIVE" }
}

$membershipItem = @{
    PK                 = @{ S = "TENANT#$TenantId" }
    SK                 = @{ S = "OP#${Issuer}#${Subject}" }
    GSI2PK             = @{ S = "USER#${Issuer}#${Subject}" }
    GSI2SK             = @{ S = "TENANT#$TenantId" }
    tenantId           = @{ S = $TenantId }
    issuer             = @{ S = $Issuer }
    subject            = @{ S = $Subject }
    roles              = @{ SS = @("OPERATOR", "VERIFIER", "TENANT_ADMIN") }
    venueIds           = @{ SS = @("ven-dev-rail-01") }
    status             = @{ S = "ACTIVE" }
    membershipRevision = @{ N = "1" }
    createdAt          = @{ S = $now }
    updatedAt          = @{ S = $now }
}

Write-Host "Provisioning Tenant ($TenantId): $(Put-ItemIfNotExists $tenantItem)"
Write-Host "Provisioning Venue (ven-dev-rail-01): $(Put-ItemIfNotExists $venue1Item)"
Write-Host "Provisioning QR Lookup (dev-rail-hub): $(Put-ItemIfNotExists $venue1QrLookup)"
Write-Host "Provisioning OperatorMembership: $(Put-ItemIfNotExists $membershipItem)"

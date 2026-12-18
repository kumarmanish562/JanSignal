param(
    [Parameter(Mandatory = $true)]
    [string]$ClientId,
    [string]$BackendBaseUrl = "http://localhost:8080"
)

$ErrorActionPreference = "Stop"

$authEndpoint = "https://ap-south-1sj8fydugu.auth.ap-south-1.amazoncognito.com/oauth2/authorize"
$tokenEndpoint = "https://ap-south-1sj8fydugu.auth.ap-south-1.amazoncognito.com/oauth2/token"
$redirectUri = "http://localhost:5173/auth/callback"

function ConvertTo-Base64Url([byte[]]$bytes) {
    return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$verifierBytes = New-Object byte[] 32
$rng.GetBytes($verifierBytes)
$codeVerifier = ConvertTo-Base64Url $verifierBytes

$sha256 = [System.Security.Cryptography.SHA256]::Create()
$challengeBytes = $sha256.ComputeHash([System.Text.Encoding]::ASCII.GetBytes($codeVerifier))
$codeChallenge = ConvertTo-Base64Url $challengeBytes

$stateBytes = New-Object byte[] 16
$rng.GetBytes($stateBytes)
$expectedState = ConvertTo-Base64Url $stateBytes

$listener = New-Object System.Net.HttpListener
$listener.Prefixes.Add("http://localhost:5173/auth/callback/")
$listener.Start()

try {
    $queryParams = @(
        "response_type=code",
        "client_id=$([Uri]::EscapeDataString($ClientId))",
        "redirect_uri=$([Uri]::EscapeDataString($redirectUri))",
        "scope=$([Uri]::EscapeDataString('openid email profile'))",
        "state=$([Uri]::EscapeDataString($expectedState))",
        "code_challenge=$([Uri]::EscapeDataString($codeChallenge))",
        "code_challenge_method=S256"
    ) -join "&"
    $authorizeUrl = "${authEndpoint}?${queryParams}"

    $parsedUri = $null
    if (-not [Uri]::TryCreate($authorizeUrl, [UriKind]::Absolute, [ref]$parsedUri) -or $parsedUri.Scheme -ne "https") {
        throw "Invalid authorization URL constructed."
    }

    Write-Host "Opening Cognito Managed Login in your browser..."
    Start-Process $authorizeUrl

    $context = $listener.GetContext()
    $query = $context.Request.QueryString
    $code = $query["code"]
    $returnedState = $query["state"]

    $html = "<html><body><h2>JanSignal PKCE Verification Complete</h2><p>You may close this tab and return to the terminal.</p></body></html>"
    $buffer = [System.Text.Encoding]::UTF8.GetBytes($html)
    $context.Response.ContentLength64 = $buffer.Length
    $context.Response.OutputStream.Write($buffer, 0, $buffer.Length)
    $context.Response.OutputStream.Close()

    if ($returnedState -ne $expectedState) {
        throw "OAuth state mismatch!"
    }
    if ([string]::IsNullOrWhiteSpace($code)) {
        throw "Authorization code missing in callback."
    }

    Write-Host "Exchanging authorization code for tokens (in-memory only)..."
    $tokenResponse = Invoke-RestMethod -Method Post -Uri $tokenEndpoint -ContentType "application/x-www-form-urlencoded" -Body @{
        grant_type    = "authorization_code"
        client_id     = $ClientId
        code          = $code
        redirect_uri  = $redirectUri
        code_verifier = $codeVerifier
    }

    $accessToken = $tokenResponse.access_token
    $idToken = $tokenResponse.id_token

    Write-Host "`n--- 1. GET /api/v1/auth/me (Access Token) ---"
    $me = Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/auth/me" -Headers @{ Authorization = "Bearer $accessToken" }
    $me | ConvertTo-Json -Depth 5

    Write-Host "`n--- 2. GET /api/v1/auth/memberships (Access Token) ---"
    $memberships = Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/auth/memberships" -Headers @{ Authorization = "Bearer $accessToken" }
    $memberships | ConvertTo-Json -Depth 5

    Write-Host "`n--- 3. Negative Check: ID Token as Bearer Token (Expected 401) ---"
    try {
        Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/auth/me" -Headers @{ Authorization = "Bearer $idToken" } | Out-Null
        Write-Warning "UNEXPECTED: ID token was accepted!"
    } catch {
        Write-Host "ID token rejected as expected: $($_.Exception.Response.StatusCode.value__)"
    }
} finally {
    $listener.Stop()
    $listener.Close()
}

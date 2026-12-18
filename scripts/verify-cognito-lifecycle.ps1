param(
    [Parameter(Mandatory = $true)]
    [string]$ClientId,
    [string]$BackendBaseUrl = "http://localhost:8080",
    [string]$TenantId = "ten-dev-01",
    [string]$VenueId = "ven-dev-rail-01",
    [string]$QrSlug = "dev-rail-hub",
    [string]$ResumeAnnouncementId = ""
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

    $html = "<html><body><h2>JanSignal Lifecycle Verification Authenticated</h2><p>You may close this tab and return to the terminal.</p></body></html>"
    $buffer = [System.Text.Encoding]::UTF8.GetBytes($html)
    $context.Response.ContentLength64 = $buffer.Length
    $context.Response.OutputStream.Write($buffer, 0, $buffer.Length)
    $context.Response.OutputStream.Close()

    if ($returnedState -ne $expectedState) { throw "OAuth state mismatch!" }
    if ([string]::IsNullOrWhiteSpace($code)) { throw "Authorization code missing." }

    $tokenResponse = Invoke-RestMethod -Method Post -Uri $tokenEndpoint -ContentType "application/x-www-form-urlencoded" -Body @{
        grant_type    = "authorization_code"
        client_id     = $ClientId
        code          = $code
        redirect_uri  = $redirectUri
        code_verifier = $codeVerifier
    }

    $accessToken = $tokenResponse.access_token
    $idToken = $tokenResponse.id_token
    $authHeaders = @{ Authorization = "Bearer $accessToken" }

    Write-Host "`n--- 1. Workspace Discovery ---"
    $me = Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/auth/me" -Headers $authHeaders
    $tenants = Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/auth/tenants" -Headers $authHeaders
    $venues = Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/auth/tenants/$TenantId/venues" -Headers $authHeaders
    $perms = Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/auth/tenants/$TenantId/venues/$VenueId/permissions" -Headers $authHeaders
    Write-Host "Authenticated: $($me.authenticated), hasActiveMembership: $($me.hasActiveMembership), Tenants: $($tenants.Count), Venues: $($venues.Count), Permissions: $($perms.permissions.Count)"

    $runId = [Guid]::NewGuid().ToString().Substring(0, 8)
    $baseAnnUrl = "$BackendBaseUrl/api/v1/operator/tenants/$TenantId/venues/$VenueId/announcements"
    $expiresAt = [DateTime]::UtcNow.AddHours(2).ToString("yyyy-MM-ddTHH:mm:ssZ")

    if (-not [string]::IsNullOrWhiteSpace($ResumeAnnouncementId)) {
        $annId = $ResumeAnnouncementId
        Write-Host "`n--- Resuming Existing Announcement: $annId ---"
    } else {
        $createBody = @{
        category = "PLATFORM_CHANGE"
        subject  = @{
            subjectType       = "TRAIN"
            subjectIdentifier = "12855"
            occurrenceKey     = "SIM-$runId"
            displayLabel      = "Train 12855"
        }
        content  = @{
            title            = "SIMULATION - Train 12855 Platform Notice"
            message          = "SIMULATION - Train 12855 will depart from Platform 2."
            location         = "Platform 2"
            scheduledTime    = "14:30"
            actionRequired   = "Proceed to Platform 2"
            priority         = "HIGH"
            sourceLanguage   = "en"
            domainAttributes = @{ trainNumber = "12855"; platform = "2"; simulation = "true" }
            expiresAt        = $expiresAt
        }
    } | ConvertTo-Json -Depth 6

    Write-Host "`n--- 2. Create Draft & Idempotency Replay ---"
    $idemCreate = "create-$runId"
    $created = Invoke-RestMethod -Method Post -Uri $baseAnnUrl -Headers ($authHeaders + @{ "Idempotency-Key" = $idemCreate }) -ContentType "application/json" -Body $createBody
    $replay = Invoke-RestMethod -Method Post -Uri $baseAnnUrl -Headers ($authHeaders + @{ "Idempotency-Key" = $idemCreate }) -ContentType "application/json" -Body $createBody
    $annId = $created.announcementId
    Write-Host "Created Announcement: $annId, Version: $($created.versionNumber), Replay Match: $($replay.announcementId -eq $annId)"

    Write-Host "`n--- 3. Submit for Verification ---"
    $submitBody = @{ expectedDraftRevision = $created.revision } | ConvertTo-Json
    $submitted = Invoke-RestMethod -Method Post -Uri "$baseAnnUrl/$annId/versions/1/submit" -Headers ($authHeaders + @{ "Idempotency-Key" = "submit-$runId" }) -ContentType "application/json" -Body $submitBody
    Write-Host "Submitted Status: $($submitted.verificationStatus)"

    Read-Host "`n[HUMAN CHECKPOINT] Press Enter to VERIFY and PUBLISH announcement $annId"

    $ver1 = Invoke-RestMethod -Method Get -Uri "$baseAnnUrl/$annId/versions/1" -Headers $authHeaders
    $verifyBody = @{
        expectedRevision           = $submitted.revision
        expectedContentFingerprint = $ver1.contentFingerprint
        notes                      = "Verified in Step 8.9.4"
    } | ConvertTo-Json
    $verified = Invoke-RestMethod -Method Post -Uri "$baseAnnUrl/$annId/versions/1/verify" -Headers ($authHeaders + @{ "Idempotency-Key" = "verify-$runId" }) -ContentType "application/json" -Body $verifyBody
    Write-Host "Verified Status: $($verified.verificationStatus)"

    $published = Invoke-RestMethod -Method Post -Uri "$baseAnnUrl/$annId/versions/1/publish" -Headers ($authHeaders + @{ "Idempotency-Key" = "publish-$runId" }) -ContentType "application/json" -Body '{"expectedAggregateRevision":1}'
    Write-Host "Published Status: $($published.publicationStatus)"

    Write-Host "`n--- 4. Anonymous Public Feed (Platform 2) ---"
    $publicFeed1 = Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/public/venues/$QrSlug/announcements"
    Write-Host "Public Feed Items: $($publicFeed1.items.Count)"
    }

    Write-Host "`n--- 5. Create Correction Version (Version 2: Platform 4) ---"
    $annMeta = Invoke-RestMethod -Method Get -Uri "$baseAnnUrl/$annId" -Headers $authHeaders
    $corrBody = @{
        expectedAggregateRevision = $annMeta.aggregateRevision
        content                   = @{
            title            = "SIMULATION - Train 12855 Platform Update"
            message          = "SIMULATION - Train 12855 will now depart from Platform 4 instead of Platform 2."
            location         = "Platform 4"
            scheduledTime    = "14:30"
            actionRequired   = "Proceed to Platform 4"
            priority         = "HIGH"
            sourceLanguage   = "en"
            domainAttributes = @{ trainNumber = "12855"; platform = "4"; simulation = "true" }
            expiresAt        = $expiresAt
        }
    } | ConvertTo-Json -Depth 6
    $ver2Check = $null
    try {
        $ver2Check = Invoke-RestMethod -Method Get -Uri "$baseAnnUrl/$annId/versions/2" -Headers $authHeaders
    } catch { }

    if ($null -eq $ver2Check) {
        $corrCreated = Invoke-RestMethod -Method Post -Uri "$baseAnnUrl/$annId/versions" -Headers ($authHeaders + @{ "Idempotency-Key" = "corr-create-$runId" }) -ContentType "application/json" -Body $corrBody
        Write-Host "Created Correction Version: $($corrCreated.versionNumber)"
        $ver2Check = Invoke-RestMethod -Method Get -Uri "$baseAnnUrl/$annId/versions/2" -Headers $authHeaders
    } else {
        Write-Host "Using Existing Version 2 (Status: $($ver2Check.verificationStatus))"
    }

    if ($ver2Check.verificationStatus -eq "DRAFT") {
        $draftRev = if ($null -ne $ver2Check.draftRevision) { $ver2Check.draftRevision } else { 1 }
        $corrSubmitBody = @{ expectedDraftRevision = $draftRev } | ConvertTo-Json
        $corrSubmitted = Invoke-RestMethod -Method Post -Uri "$baseAnnUrl/$annId/versions/2/submit" -Headers ($authHeaders + @{ "Idempotency-Key" = "corr-submit-$runId" }) -ContentType "application/json" -Body $corrSubmitBody
        Write-Host "Submitted Version 2 Status: $($corrSubmitted.verificationStatus)"
    } else {
        $corrSubmitted = $ver2Check
    }

    if ($corrSubmitted.verificationStatus -eq "PENDING_VERIFICATION") {
        Read-Host "`n[HUMAN CHECKPOINT] Press Enter to VERIFY Version 2 (triggers automatic reconciliation)"
        $ver2 = Invoke-RestMethod -Method Get -Uri "$baseAnnUrl/$annId/versions/2" -Headers $authHeaders
        $corrVerifyBody = @{
            expectedRevision           = $corrSubmitted.revision
            expectedContentFingerprint = $ver2.contentFingerprint
            notes                      = "Verified correction in Step 8.9.5"
        } | ConvertTo-Json
        $corrVerified = Invoke-RestMethod -Method Post -Uri "$baseAnnUrl/$annId/versions/2/verify" -Headers ($authHeaders + @{ "Idempotency-Key" = "corr-verify-$runId" }) -ContentType "application/json" -Body $corrVerifyBody
        Write-Host "Verified Version 2 Status: $($corrVerified.verificationStatus)"
    } else {
        Write-Host "Version 2 Already Verified (Status: $($corrSubmitted.verificationStatus))"
    }

    Write-Host "`n--- 6. Reconciliation Conflict Discovery & Resolution ---"
    $reconBase = "$BackendBaseUrl/api/v1/operator/tenants/$TenantId/venues/$VenueId/reconciliation"
    $conflicts = Invoke-RestMethod -Method Get -Uri "$reconBase/conflicts" -Headers $authHeaders
    $targetConflict = $conflicts.items | Where-Object {
        $_.selectedAnnouncementId -eq $annId -and $_.status -eq "PENDING"
    } | Select-Object -First 1
    if ($null -eq $targetConflict) {
        throw "Expected PENDING reconciliation conflict for $annId was not found."
    }
    Write-Host "Detected Conflict: $($targetConflict.reconciliationId) ($($targetConflict.matchOutcome))"

    Read-Host "`n[HUMAN CHECKPOINT] Press Enter to APPROVE_SUPERSESSION and SUPERSEDE Platform 2 with Platform 4"
    $expPubRev = if ($null -ne $targetConflict.expectedPublicationRevision) { $targetConflict.expectedPublicationRevision } else { 1 }
    $resolveBody = @{
        resolutionType              = "APPROVE_SUPERSESSION"
        selectedAnnouncementId      = $annId
        selectedVersion             = 2
        expectedPublicationRevision = $expPubRev
        reason                      = "Confirmed Platform 4 update in Step 8.9.7"
    } | ConvertTo-Json
    $resolved = Invoke-RestMethod -Method Post -Uri "$reconBase/conflicts/$($targetConflict.reconciliationId)/resolve" -Headers ($authHeaders + @{ "Idempotency-Key" = "resolve-$runId" }) -ContentType "application/json" -Body $resolveBody
    Write-Host "Conflict Resolved: $($resolved.status) ($($resolved.resolutionType))"

    $annMetaForSup = Invoke-RestMethod -Method Get -Uri "$baseAnnUrl/$annId" -Headers $authHeaders
    $supersedeBody = @{
        reconciliationId            = $targetConflict.reconciliationId
        expectedPublicationRevision = $expPubRev
        expectedAggregateRevision   = $annMetaForSup.aggregateRevision
    } | ConvertTo-Json
    $superseded = Invoke-RestMethod -Method Post -Uri "$baseAnnUrl/$annId/versions/2/supersede" -Headers ($authHeaders + @{ "Idempotency-Key" = "supersede-$runId" }) -ContentType "application/json" -Body $supersedeBody
    Write-Host "Superseded! Current Version: $($superseded.versionNumber), Status: $($superseded.publicationStatus)"

    Write-Host "`n--- 7. Public Feed (After Supersession) & Version History ---"
    $publicItem = Invoke-RestMethod -Method Get -Uri "$BackendBaseUrl/api/v1/public/venues/$QrSlug/announcements/$annId"
    Write-Host "Public Current Location: $($publicItem.location)"
    $history = Invoke-RestMethod -Method Get -Uri "$baseAnnUrl/$annId/versions" -Headers $authHeaders
    Write-Host "Version History Count: $($history.items.Count)"

    Write-Host "`n--- 8. Negative Security Checks ---"
    foreach ($check in @(
        @{ Name = "No Token"; Url = "$BackendBaseUrl/api/v1/auth/me"; Headers = @{} },
        @{ Name = "ID Token"; Url = "$BackendBaseUrl/api/v1/auth/me"; Headers = @{ Authorization = "Bearer $idToken" } },
        @{ Name = "Unauthorized Tenant"; Url = "$BackendBaseUrl/api/v1/auth/tenants/ten-unauth-99/venues"; Headers = $authHeaders },
        @{ Name = "Unauthorized Venue"; Url = "$BackendBaseUrl/api/v1/auth/tenants/$TenantId/venues/ven-unauth-99/permissions"; Headers = $authHeaders }
    )) {
        try {
            Invoke-RestMethod -Method Get -Uri $check.Url -Headers $check.Headers | Out-Null
            Write-Warning "$($check.Name): UNEXPECTED 200"
        } catch {
            Write-Host "$($check.Name): HTTP $($_.Exception.Response.StatusCode.value__)"
        }
    }
} finally {
    $listener.Stop()
    $listener.Close()
}

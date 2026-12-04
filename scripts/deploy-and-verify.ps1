# Arshad Collection - Automated Supabase Migration, Edge Function Deploy, Verification & Android Release Script
# Usage (PowerShell 7+ / Windows PowerShell):
#   $env:SUPABASE_ACCESS_TOKEN       = "<your-personal-supabase-access-token>"
#   $env:SUPABASE_DB_PASSWORD        = "<your-supabase-db-password>"
#   $env:AUTO_MIGRATE_DEPLOY_SECRET  = "<high-entropy-deploy-secret>"
#   $env:SUPABASE_ANON_KEY           = "<project-anon-or-publishable-key>"
#   .\scripts\deploy-and-verify.ps1

param(
    [string]$ProjectRef = "zfufthkakvhbfgpggrhq",
    [switch]$SkipAndroidBuild
)

$ErrorActionPreference = "Stop"

Write-Host "=== 1. Checking Prerequisites ===" -ForegroundColor Cyan
$supabaseCmd = Get-Command supabase -ErrorAction SilentlyContinue
if (-not $supabaseCmd) {
    throw "Supabase CLI ('supabase') is not installed or not in PATH. Install via: winget install Supabase.CLI"
}
if (-not $env:SUPABASE_ACCESS_TOKEN) {
    throw "SUPABASE_ACCESS_TOKEN environment variable is required to deploy migrations & edge functions."
}
if (-not $env:SUPABASE_DB_PASSWORD) {
    throw "SUPABASE_DB_PASSWORD environment variable is required for supabase link & db push."
}
if (-not $env:AUTO_MIGRATE_DEPLOY_SECRET) {
    throw "AUTO_MIGRATE_DEPLOY_SECRET environment variable is required to authenticate deployment verification calls."
}

$gradleCmd = if (Get-Command gradle -ErrorAction SilentlyContinue) { "gradle" } elseif (Test-Path ".\gradlew.bat") { ".\gradlew.bat" } else { $null }
if (-not $SkipAndroidBuild -and -not $gradleCmd) {
    throw "Gradle is not available in PATH and gradlew.bat was not found."
}

Write-Host "`n=== 2. Auditing Codebase for Secret Leaks ===" -ForegroundColor Cyan
$forbiddenPatterns = @("SERVICE_ROLE_KEY", "SUPABASE_DB_URL", "SUPABASE_ACCESS_TOKEN", "AUTO_MIGRATE_DEPLOY_SECRET", "Copy SQL", "View SQL")
$scanTargets = @("app\src\main", ".env.example")
foreach ($pattern in $forbiddenPatterns) {
    $hits = Select-String -Path $scanTargets -Pattern $pattern -SimpleMatch -Recurse -ErrorAction SilentlyContinue
    if ($hits) {
        $hits | Format-Table Path, LineNumber, Line
        throw "Forbidden secret or manual SQL string matched pattern: $pattern"
    }
}
Write-Host "OK: No server secrets or manual SQL UI leaks found in client sources." -ForegroundColor Green

Write-Host "`n=== 3. Linking Supabase Project ($ProjectRef) & Applying Idempotent SQL Migrations ===" -ForegroundColor Cyan
supabase link --project-ref $ProjectRef --password $env:SUPABASE_DB_PASSWORD
if ($LASTEXITCODE -ne 0) { throw "supabase link failed." }

supabase db push
if ($LASTEXITCODE -ne 0) { throw "supabase db push failed." }

Write-Host "`n=== 4. Configuring Edge Function Secrets & Deploying Functions ===" -ForegroundColor Cyan
supabase secrets set "AUTO_MIGRATE_DEPLOY_SECRET=$($env:AUTO_MIGRATE_DEPLOY_SECRET)" --project-ref $ProjectRef
if ($LASTEXITCODE -ne 0) { throw "Failed setting AUTO_MIGRATE_DEPLOY_SECRET." }

if ($env:SUPABASE_DB_URL) {
    Write-Host "Configuring server-side SUPABASE_DB_URL secret..." -ForegroundColor Yellow
    supabase secrets set "SUPABASE_DB_URL=$($env:SUPABASE_DB_URL)" --project-ref $ProjectRef
}
if ($env:FIREBASE_SERVICE_ACCOUNT_JSON) {
    Write-Host "Configuring server-side FIREBASE_SERVICE_ACCOUNT_JSON secret..." -ForegroundColor Yellow
    supabase secrets set "FIREBASE_SERVICE_ACCOUNT_JSON=$($env:FIREBASE_SERVICE_ACCOUNT_JSON)" --project-ref $ProjectRef
}
if ($env:ARSHAD_ADMIN_EMAIL) {
    supabase secrets set "ARSHAD_ADMIN_EMAIL=$($env:ARSHAD_ADMIN_EMAIL)" --project-ref $ProjectRef
}

supabase functions deploy auto-migrate-sync --no-verify-jwt --project-ref $ProjectRef
if ($LASTEXITCODE -ne 0) { throw "Failed to deploy auto-migrate-sync." }

supabase functions deploy send-push-notification --no-verify-jwt --project-ref $ProjectRef
if ($LASTEXITCODE -ne 0) { throw "Failed to deploy send-push-notification." }

supabase functions deploy firebase-auth-bridge --no-verify-jwt --project-ref $ProjectRef
if ($LASTEXITCODE -ne 0) { throw "Failed to deploy firebase-auth-bridge." }

supabase functions deploy website-app-sync --no-verify-jwt --project-ref $ProjectRef
if ($LASTEXITCODE -ne 0) { throw "Failed to deploy website-app-sync." }

Write-Host "`n=== 5. Security Check: Confirming Unauthenticated Edge Function Calls Return 401/403 ===" -ForegroundColor Cyan
$baseUrl = "https://$ProjectRef.supabase.co"
foreach ($probe in @(
    @{ Url = "$baseUrl/functions/v1/auto-migrate-sync"; Body = '{"action":"auto_heal"}' },
    @{ Url = "$baseUrl/functions/v1/send-push-notification"; Body = '{"title":"Probe","message":"ShouldFail"}' },
    @{ Url = "$baseUrl/functions/v1/firebase-auth-bridge"; Body = '{}' },
    @{ Url = "$baseUrl/functions/v1/website-app-sync"; Body = '{"action":"sync_health"}' }
)) {
    $status = $null
    try {
        $resp = Invoke-WebRequest -Method Post -Uri $probe.Url -ContentType "application/json" -Body $probe.Body -UseBasicParsing
        $status = [int]$resp.StatusCode
    } catch {
        $status = [int]$_.Exception.Response.StatusCode.value__
    }
    if ($status -ne 401 -and $status -ne 403 -and $status -ne 503) {
        throw "SECURITY FAILURE: $($probe.Url) allowed unauthenticated caller (HTTP $status)"
    }
    Write-Host "OK: $($probe.Url) rejected unauthenticated caller with HTTP $status." -ForegroundColor Green
}

Write-Host "`n=== 6. Triggering Authenticated Auto-Heal, Schema Reload & Live Verification ===" -ForegroundColor Cyan
$deployHeaders = @{
    "Content-Type"    = "application/json"
    "x-deploy-secret" = $env:AUTO_MIGRATE_DEPLOY_SECRET
}
$healBody = @{ action = "auto_heal"; reason = "powershell_deploy_verify" } | ConvertTo-Json
$healResp = Invoke-RestMethod -Method Post -Uri "$baseUrl/functions/v1/auto-migrate-sync" -Headers $deployHeaders -Body $healBody
Write-Host "auto_heal response: $($healResp | ConvertTo-Json -Compress)" -ForegroundColor Green
if (-not $healResp.ok) { throw "auto_heal reported ok=false." }

$verifyBody = @{ action = "verify" } | ConvertTo-Json
$verifyResp = Invoke-RestMethod -Method Post -Uri "$baseUrl/functions/v1/auto-migrate-sync" -Headers $deployHeaders -Body $verifyBody
Write-Host "verify response: $($verifyResp | ConvertTo-Json -Compress)" -ForegroundColor Green
if (-not $verifyResp.ok) { throw "verify reported unresolved schema issues." }

if ($env:SUPABASE_ANON_KEY) {
    $restHeaders = @{
        "apikey"        = $env:SUPABASE_ANON_KEY
        "Authorization" = "Bearer $env:SUPABASE_ANON_KEY"
    }
    Invoke-WebRequest -Uri "$baseUrl/rest/v1/flash_sales?select=id,title,start_time_ms,end_time_ms,is_manually_active,status,items_json&limit=1" -Headers $restHeaders -UseBasicParsing | Out-Null
    Invoke-WebRequest -Uri "$baseUrl/rest/v1/banners?select=id,title,subtitle,button_text,target_category,link_url,sort_order,is_active&limit=1" -Headers $restHeaders -UseBasicParsing | Out-Null
    Invoke-WebRequest -Uri "$baseUrl/rest/v1/products?select=id,name,slug,category_id,price,stock,is_active&limit=1" -Headers $restHeaders -UseBasicParsing | Out-Null
    Invoke-WebRequest -Uri "$baseUrl/rest/v1/categories?select=id,name,slug,sort_order,is_active&limit=1" -Headers $restHeaders -UseBasicParsing | Out-Null
    Write-Host "OK: Live PostgREST verified HTTP 200 on flash_sales, banners, products, and categories." -ForegroundColor Green

    # Confirm anonymous POST to banners is blocked by RLS
    $anonBannerStatus = $null
    try {
        $r = Invoke-WebRequest -Method Post -Uri "$baseUrl/rest/v1/banners" -Headers ($restHeaders + @{ "Content-Type" = "application/json" }) -Body '{"title":"UnauthorizedProbe"}' -UseBasicParsing
        $anonBannerStatus = [int]$r.StatusCode
    } catch {
        $anonBannerStatus = [int]$_.Exception.Response.StatusCode.value__
    }
    if ($anonBannerStatus -eq 200 -or $anonBannerStatus -eq 201) {
        throw "RLS FAILURE: anonymous user was able to insert into banners (HTTP $anonBannerStatus)."
    }
    Write-Host "OK: Anonymous banner write rejected by RLS (HTTP $anonBannerStatus)." -ForegroundColor Green
}

if (-not $SkipAndroidBuild) {
    Write-Host "`n=== 7. Running Android Unit/Robolectric Tests & Release APK Build ===" -ForegroundColor Cyan
    & $gradleCmd :app:testDebugUnitTest :app:assembleRelease
    if ($LASTEXITCODE -ne 0) { throw "Gradle test/release build failed." }
    Write-Host "OK: Tests passed and release APK assembled at app\build\outputs\apk\release\" -ForegroundColor Green
}

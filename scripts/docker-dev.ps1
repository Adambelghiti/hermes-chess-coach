#Requires -Version 5.1
<#
.SYNOPSIS
    Builds and starts the Docker Compose stack with a fresh local bearer token.

.DESCRIPTION
    The backend stores only SHA-256 token hashes. This script generates a
    high-entropy token, puts its hash in HERMES_AUTH_TOKENS for this Compose
    process, starts the stack, and prints the raw token once. Paste that token
    into the frontend Connect screen. Re-run the script to rotate it.

    By default Docker assigns a free loopback port to the frontend and the
    backend, so this stack cannot collide with other Docker projects. The
    script discovers the real frontend port and prints its URL. Set
    FRONTEND_PORT (or BACKEND_PORT) to pin a port instead.

.PARAMETER Down
    Stop and remove the Compose stack instead of starting it.
#>
[CmdletBinding()]
param(
    [switch]$Down
)

function Test-LoopbackPortFree {
    param([int]$Port)

    $listener = $null
    try {
        $listener = [System.Net.Sockets.TcpListener]::new(
            [System.Net.IPAddress]::Loopback,
            $Port
        )
        $listener.Start()
        return $true
    } catch {
        return $false
    } finally {
        if ($listener) {
            try { $listener.Stop() } catch { }
        }
    }
}

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root

try {
    if ($Down) {
        # `down` still needs the Compose variable to interpolate, but no real
        # credential or running backend is required.
        if (-not $env:HERMES_AUTH_TOKENS) {
            $env:HERMES_AUTH_TOKENS = 'cleanup:USER:' + ('0' * 64)
        }
        docker compose down
        exit $LASTEXITCODE
    }

    # Generate 32 random bytes and use a URL-safe token format accepted by the
    # backend (base64url without padding, 43 characters).
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        $rng.Dispose()
    }
    $token = [Convert]::ToBase64String($bytes).Replace('+', '-').Replace('/', '_').TrimEnd('=')

    $sha = [Security.Cryptography.SHA256]::Create()
    try {
        $hashBytes = $sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($token))
    } finally {
        $sha.Dispose()
    }
    $hash = ($hashBytes | ForEach-Object { $_.ToString('x2') }) -join ''

    # Compose reads this from the invoking process. The raw token is never
    # written to .env or to the backend environment.
    $env:HERMES_AUTH_TOKENS = "developer:USER:$hash"

    # Docker chooses a free host port when FRONTEND_PORT/BACKEND_PORT are unset.
    # Only warn when the operator pinned a port that is already taken.
    if ($env:FRONTEND_PORT -and -not (Test-LoopbackPortFree ([int]$env:FRONTEND_PORT))) {
        Write-Warning "FRONTEND_PORT=$($env:FRONTEND_PORT) is already in use. Compose may fail to bind it."
    }

    docker compose up --build -d
    $composeExit = $LASTEXITCODE

    # Discover the host port Docker actually assigned to the frontend. This is
    # the source of truth even when FRONTEND_PORT was pinned.
    $frontendPort = $null
    if ($composeExit -eq 0) {
        for ($attempt = 0; $attempt -lt 30 -and -not $frontendPort; $attempt++) {
            # Do not pipe this through Select-Object: stopping the pipeline
            # early makes PowerShell report a non-zero $LASTEXITCODE.
            $mapping = @(docker compose port frontend 8080 2>$null)
            if ($LASTEXITCODE -eq 0 -and $mapping.Count -gt 0) {
                $line = [string]$mapping[0]
                $frontendPort = $line.Substring($line.LastIndexOf(':') + 1).Trim()
            }
            if (-not $frontendPort) {
                Start-Sleep -Seconds 1
            }
        }
    }

    if (-not $frontendPort -and $env:FRONTEND_PORT) {
        $frontendPort = $env:FRONTEND_PORT
    }

    $url = if ($frontendPort) { "http://localhost:$frontendPort" } else { $null }

    Write-Host ''
    if ($url) {
        Write-Host "Frontend: $url" -ForegroundColor Green
    }
    Write-Host 'Token (paste it into the Connect screen):' -ForegroundColor Yellow
    Write-Host "  $token"
    Write-Host ''

    if ($composeExit -ne 0) {
        Write-Host 'Compose could not start the full stack. Current containers:' -ForegroundColor Red
        docker compose ps -a
        exit $composeExit
    }

    if (-not $url) {
        Write-Host 'Could not determine the frontend port. Inspect it with:' -ForegroundColor Yellow
        Write-Host '  docker compose port frontend 8080'
        exit 1
    }

    Write-Host "Waiting for $url ..."
    $ready = $false
    $status = $null
    for ($attempt = 0; $attempt -lt 45; $attempt++) {
        try {
            $status = Invoke-RestMethod `
                -Uri "$url/api/coach/status" `
                -Headers @{ Authorization = "Bearer $token" } `
                -TimeoutSec 5
            $ready = $true
            break
        } catch {
            Start-Sleep -Seconds 2
        }
    }

    if ($ready) {
        Write-Host "Engine/status response: $($status | ConvertTo-Json -Compress)"
    } else {
        Write-Host 'The stack is still starting. Follow it with:' -ForegroundColor Yellow
        Write-Host '  docker compose logs -f backend'
    }
} finally {
    Pop-Location
}

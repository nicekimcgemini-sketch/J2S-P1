#Requires -Version 5.1
<#
.SYNOPSIS
    J2S-P1 검증 하네스. 커밋/배포 전에 실행해서 두 모듈이 모두 정상인지 확인한다.

.DESCRIPTION
    - rules          : 휴가 규칙 기준 파일(scripts/leave-rules.json) 점검 — 설정·테스트와 어긋나지 않는지 확인
    - backend        : Maven Wrapper 로 단위/슬라이스 테스트 실행 (H2, Supabase 접속 불필요)
    - frontend-admin : tsc --noEmit 타입체크 + vite 프로덕션 빌드

    각 모듈 폴더에 node_modules 가 없으면 자동으로 npm install 을 먼저 실행한다.

.PARAMETER Rules
    휴가 규칙 기준만 점검한다.
.PARAMETER Backend
    백엔드만 검증한다.
.PARAMETER Frontend
    frontend-admin 만 검증한다.
.PARAMETER SkipBuild
    frontend-admin 의 vite build 단계를 생략하고 타입체크만 한다 (빠른 반복 작업용).

.EXAMPLE
    .\scripts\check.ps1
.EXAMPLE
    .\scripts\check.ps1 -Backend
.EXAMPLE
    .\scripts\check.ps1 -Frontend -SkipBuild
#>
[CmdletBinding()]
param(
    [switch]$Rules,
    [switch]$Backend,
    [switch]$Frontend,
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot

# 아무 스위치도 안 주면 전체 실행
$runAll = -not ($Rules -or $Backend -or $Frontend)

$results = New-Object System.Collections.Generic.List[object]

function Invoke-Step {
    param(
        [string]$Name,
        [string]$WorkingDir,
        [scriptblock]$Action
    )
    Write-Host ""
    Write-Host "==> $Name" -ForegroundColor Cyan
    $prevLoc = Get-Location
    try {
        Set-Location $WorkingDir
        # PowerShell 5.1 은 네이티브 명령의 stderr(JDK 경고 등)를 오류로 바꿔 'Stop' 에서 실패 처리하므로, 성공 여부는 종료 코드로만 판단한다
        $ErrorActionPreference = 'Continue'
        & $Action
        if ($LASTEXITCODE -ne 0 -and $null -ne $LASTEXITCODE) {
            throw "exit code $LASTEXITCODE"
        }
        $results.Add([pscustomobject]@{ Step = $Name; Ok = $true; Detail = '' })
        Write-Host "[OK] $Name" -ForegroundColor Green
    }
    catch {
        $results.Add([pscustomobject]@{ Step = $Name; Ok = $false; Detail = $_.Exception.Message })
        Write-Host "[FAIL] $Name : $($_.Exception.Message)" -ForegroundColor Red
    }
    finally {
        Set-Location $prevLoc
    }
}

function Ensure-NodeModules {
    param([string]$Dir, [string]$Label)
    if (-not (Test-Path (Join-Path $Dir 'node_modules'))) {
        Invoke-Step -Name "$Label : npm install" -WorkingDir $Dir -Action { npm install }
    }
}

# ------------------------------------------------------------ 휴가 규칙
# 규칙이 코드에서만 굴러다니면 조용히 바뀌므로, 기준은 scripts/leave-rules.json 하나에만 두고
# 실제 동작과의 대조는 backend 의 FreelanceLeaveRulesSpecTest 가 한다 (아래 mvn test 에 포함).
if ($runAll -or $Rules) {
    Invoke-Step -Name '휴가 규칙 기준 (scripts/leave-rules.json)' -WorkingDir $repoRoot -Action {
        $global:LASTEXITCODE = 0
        node (Join-Path $PSScriptRoot 'check-leave-rules.mjs')
    }
}

# ---------------------------------------------------------------- backend
if ($runAll -or $Backend) {
    $backendDir = Join-Path $repoRoot 'backend'
    $mvnw = if ($IsWindows -or $env:OS -eq 'Windows_NT') { '.\mvnw.cmd' } else { './mvnw' }
    Invoke-Step -Name 'backend: mvn test (H2, Supabase 미접속)' -WorkingDir $backendDir -Action {
        & $mvnw -B test
    }
}

# ------------------------------------------------------------- frontend
if ($runAll -or $Frontend) {
    $feDir = Join-Path $repoRoot 'frontend-admin'
    Ensure-NodeModules -Dir $feDir -Label 'frontend-admin'
    Invoke-Step -Name 'frontend-admin: typecheck' -WorkingDir $feDir -Action {
        npm run typecheck
    }
    if (-not $SkipBuild) {
        Invoke-Step -Name 'frontend-admin: build' -WorkingDir $feDir -Action {
            npm run build
        }
    }
}

# --------------------------------------------------------------- summary
Write-Host ""
Write-Host '================ 결과 요약 ================' -ForegroundColor Yellow
$results | ForEach-Object {
    $mark = if ($_.Ok) { '[OK]  ' } else { '[FAIL]' }
    $color = if ($_.Ok) { 'Green' } else { 'Red' }
    Write-Host "$mark $($_.Step)" -ForegroundColor $color
}

$failed = $results | Where-Object { -not $_.Ok }
if ($failed.Count -gt 0) {
    Write-Host ""
    Write-Host "$($failed.Count)개 단계 실패." -ForegroundColor Red
    exit 1
}
else {
    Write-Host ""
    Write-Host '모든 검증 통과.' -ForegroundColor Green
    exit 0
}

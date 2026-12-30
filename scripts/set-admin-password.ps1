# 운영 관리자(admin) 비밀번호 변경.
# 입력한 값은 화면·명령 기록에 남지 않고 Secret Manager 에만 저장된다.
# 사용법: powershell -ExecutionPolicy Bypass -File scripts\set-admin-password.ps1
$ErrorActionPreference = 'Stop'
$project = 'j2s-p1-attendance'
$secret = 'j2s-admin-password'

function Read-Secret([string]$prompt) {
    $secure = Read-Host $prompt -AsSecureString
    return (New-Object System.Net.NetworkCredential('', $secure)).Password
}

$password = Read-Secret '새 관리자 비밀번호 (12~64자)'
if ($password.Length -lt 12 -or $password.Length -gt 64 -or $password -ne $password.Trim()) {
    Write-Host '비밀번호는 12~64자이고 앞뒤에 공백이 없어야 합니다.' -ForegroundColor Red
    exit 1
}
if ($password -cne (Read-Secret '한 번 더 입력')) {
    Write-Host '두 번 입력한 비밀번호가 다릅니다.' -ForegroundColor Red
    exit 1
}

$file = [System.IO.Path]::GetTempFileName()
try {
    [System.IO.File]::WriteAllText($file, $password, (New-Object System.Text.UTF8Encoding($false)))
    & gcloud.cmd secrets versions add $secret "--data-file=$file" "--project=$project" --quiet
    if ($LASTEXITCODE -ne 0) { Write-Host '비밀번호 저장에 실패했습니다.' -ForegroundColor Red; exit 1 }
} finally {
    Remove-Item $file -Force
}

Write-Host '저장했습니다. 서버에 적용합니다 (1분 정도 걸립니다)...'
$stamp = Get-Date -Format 'yyyyMMddHHmmss'
& gcloud.cmd run services update j2s-backend "--project=$project" --region=asia-northeast3 "--update-secrets=ADMIN_PASSWORD=${secret}:latest" "--update-env-vars=ADMIN_PASSWORD_UPDATED_AT=$stamp" --quiet
if ($LASTEXITCODE -ne 0) { Write-Host '서버 적용에 실패했습니다. 다시 실행해주세요.' -ForegroundColor Red; exit 1 }
Write-Host '완료. 새 비밀번호로 로그인하세요: https://j2sp1.web.app/admin/login' -ForegroundColor Green

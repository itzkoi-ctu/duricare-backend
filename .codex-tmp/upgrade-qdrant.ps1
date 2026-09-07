$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath 'E:\CTU\LuanVan\duricare-backend\DuriCare'
$override = 'E:\CTU\LuanVan\duricare-backend\.codex-tmp\qdrant-upgrade.override.yml'
$versions = @('v1.13.6', 'v1.14.1', 'v1.15.5', 'v1.16.3', 'v1.17.1')

# Download before stopping the database, keeping downtime limited to migration.
foreach ($version in $versions) {
    Write-Output "Pulling Qdrant $version"
    docker pull "qdrant/qdrant:$version"
    if ($LASTEXITCODE -ne 0) { throw "Image pull failed: $version" }
}

$backup = 'E:\CTU\LuanVan\duricare-backend\.codex-tmp\qdrant-backup-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
New-Item -ItemType Directory -Path $backup | Out-Null
docker stop duricare-qdrant
if ($LASTEXITCODE -ne 0) { throw 'Cannot stop Qdrant for consistent backup' }
try {
    docker cp 'duricare-qdrant:/qdrant/storage' $backup
    if ($LASTEXITCODE -ne 0) { throw 'Cannot back up Qdrant storage' }
} finally {
    docker start duricare-qdrant
}
Write-Output "Storage backup: $backup"

$entry = Get-Content .env | Where-Object { $_ -match '^\s*QDRANT_API_KEY\s*=' } | Select-Object -First 1
if (-not $entry) { throw 'Missing QDRANT_API_KEY' }
$key = ($entry -split '=',2)[1].Trim().Trim('"').Trim("'")
$headers = @{ 'api-key' = $key }

try {
    foreach ($version in $versions) {
        $env:DURICARE_QDRANT_UPGRADE_TAG = $version
        Write-Output "Migrating to Qdrant $version"
        docker compose -f docker-compose.yml -f $override up -d --no-deps qdrant
        if ($LASTEXITCODE -ne 0) { throw "Container update failed: $version" }
        $ready = $false
        for ($attempt = 0; $attempt -lt 30; $attempt++) {
            try {
                $info = Invoke-RestMethod -Uri 'http://localhost:6333/' -Headers $headers -TimeoutSec 3
                $collections = Invoke-RestMethod -Uri 'http://localhost:6333/collections' -Headers $headers -TimeoutSec 3
                if ($info.version -eq $version.TrimStart('v')) {
                    $ready = $true
                    break
                }
            } catch { }
            Start-Sleep -Seconds 2
        }
        if (-not $ready) { throw "Qdrant $version did not become ready; stop before the next migration" }
        Write-Output "Verified server $($info.version); collections: $($collections.result.collections.name -join ', ')"
    }
} finally {
    Remove-Item Env:DURICARE_QDRANT_UPGRADE_TAG -ErrorAction SilentlyContinue
}

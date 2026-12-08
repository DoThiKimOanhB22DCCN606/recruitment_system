$ErrorActionPreference = 'Stop'

# Windows PowerShell 5.1 pipes text to native programs as ASCII by default, which turns every
# Vietnamese character into '?'. Send and read UTF-8 instead.
$OutputEncoding = New-Object System.Text.UTF8Encoding $false
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding $false

# Builds the complete manual-test world (all accounts, companies, candidates, jobs, applications,
# interviews and offers), checks its cross-service consistency, uploads the CV files and reindexes
# job search. Safe to re-run: it resets the demo world. The backend must be running.
$seedSql = Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'seed-full.sql')
$verifySql = Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'verify-seed.sql')

# Docker writes progress to stderr. With 'Stop', Windows PowerShell 5.1 turns that into a
# terminating error when stderr is redirected, so rely on $LASTEXITCODE for docker calls instead.
$ErrorActionPreference = 'Continue'

Write-Host '1/4 Seeding the database...'
$seedSql | docker compose exec -T rms-postgres psql -U rms_user -d rms -q -v ON_ERROR_STOP=1 | Out-Null
if ($LASTEXITCODE -ne 0) { throw "Seeding failed with exit code $LASTEXITCODE." }

Write-Host '2/4 Checking cross-service consistency...'
$verifySql | docker compose exec -T rms-postgres psql -U rms_user -d rms -q -v ON_ERROR_STOP=1
if ($LASTEXITCODE -ne 0) { throw 'The seeded data broke a consistency rule (see FAIL lines above).' }

Write-Host '3/4 Uploading CV files...'
# Every seeded CV row has its own PDF, generated from the candidate's profile by
# infra/minio/generate-cvs.py into infra/minio/cvs/<candidate_id>/<file_name>.
$cvDir = Join-Path $PSScriptRoot '..\minio\cvs'
$rows = 'SELECT id, candidate_id, file_name, object_key FROM candidate_db.candidate_cvs WHERE candidate_id BETWEEN 91001 AND 91026 ORDER BY id;' |
    docker compose exec -T rms-postgres psql -U rms_user -d rms -At
if ($LASTEXITCODE -ne 0) { throw 'Could not list the seeded CVs.' }
$copies = @()
$sizes = @()
foreach ($row in ($rows | Where-Object { $_ })) {
    $id, $candidateId, $fileName, $objectKey = $row -split '\|'
    $local = Join-Path $cvDir "$candidateId\$fileName"
    if (-not (Test-Path $local)) {
        throw "Missing CV file $local for CV $id. Run: python infra/minio/generate-cvs.py"
    }
    $copies += "aws --endpoint-url http://rms-minio:9000 s3 cp '/cvs/$candidateId/$fileName' 's3://candidate-cvs/$objectKey' --only-show-errors"
    $sizes += "($id, $((Get-Item $local).Length))"
}
docker compose --profile demo run --rm rms-demo-assets "set -e; aws --endpoint-url http://rms-minio:9000 s3api create-bucket --bucket candidate-cvs 2>/dev/null || true; $($copies -join ' && ')"
if ($LASTEXITCODE -ne 0) { throw "CV upload failed with exit code $LASTEXITCODE." }
"UPDATE candidate_db.candidate_cvs cv SET file_size = v.size FROM (VALUES $($sizes -join ', ')) AS v(id, size) WHERE cv.id = v.id;" |
    docker compose exec -T rms-postgres psql -U rms_user -d rms -q -v ON_ERROR_STOP=1 | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not record the CV file sizes.' }

Write-Host '4/4 Restarting rms-job to reindex job search...'
docker compose restart rms-job | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not restart rms-job to index the seeded jobs.' }

Write-Host 'Demo world is ready. All accounts use the password Demo123! (see README.md, "Manual test data").'

# Run using Windows PowerShell 5.1. Synthetic references only, fake Docker only.
param([Parameter(Mandatory=$true)][string]$Packet,[Parameter(Mandatory=$true)][string]$Output)
$ErrorActionPreference='Stop';$checks=New-Object System.Collections.Generic.List[string]
function Assert-Test([string]$Name,[bool]$Ok) { if (-not $Ok) { throw "FAIL_$Name" };$checks.Add($Name) }
$tools=Split-Path $PSScriptRoot -Parent
$python='C:/Users/default.LAPTOP-9T9UMS3I/AppData/Local/Programs/Python/Python310/python.exe'
$nativePath=Join-Path (Split-Path $Output -Parent) "TEST native đ space'backtick``.json"
$nativeScript=Join-Path (Split-Path $Output -Parent) 'native-argv.py'
@'
import json,sys
from pathlib import Path
Path(sys.argv[1]).write_text(json.dumps(sys.argv[2:],ensure_ascii=False),encoding='utf8')
'@ | Set-Content -LiteralPath $nativeScript -Encoding UTF8
$nativeArguments=@('-X','utf8',$nativeScript,$nativePath,"đ space'backtick``",'TEST=equals')
& $python @nativeArguments
if ($LASTEXITCODE -ne 0) { throw 'NATIVE_ARGUMENT_FAILURE' }
$nativeResult=Get-Content -LiteralPath $nativePath -Raw -Encoding UTF8 | ConvertFrom-Json
Assert-Test 'windows_native_argument_array_unicode_space_apostrophe_backtick' ($nativeResult[0] -ceq "đ space'backtick``" -and $nativeResult[1] -ceq 'TEST=equals')
. (Join-Path $tools 'Restore-RagLivePrivate.ps1')
$id='a'*64;$image='sha256:'+('b'*64);$owner='c'*64;$script:reads=0
$fakeDocker={param([string[]]$Arguments) if ($Arguments[2] -like '*Config.Env*') { $script:reads++;return '["GEMINI_API_KEY=TEST-equals=Unicode-\u0111","UNRELATED=TEST-never-import"]' };return ($id+'|'+$image+'|'+(@{'duricare.control'=$owner} | ConvertTo-Json -Compress)) }
$prior=[Environment]::GetEnvironmentVariable('GEMINI_API_KEY','Process');$other=[Environment]::GetEnvironmentVariable('UNRELATED','Process')
try {
    Import-RagLiveOwnedPrivateEnvironment -ContainerId $id -ExpectedImageId $image -ExpectedOwnerRecordSha $owner -References @('GEMINI_API_KEY') -Docker $fakeDocker
    Assert-Test 'fake_owned_env_exact_projection_unicode_equals' ([Environment]::GetEnvironmentVariable('GEMINI_API_KEY','Process') -ceq 'TEST-equals=Unicode-đ')
    Assert-Test 'unrelated_env_not_imported' ([Environment]::GetEnvironmentVariable('UNRELATED','Process') -ceq $other)
    $script:reads=0
    try { Import-RagLiveOwnedPrivateEnvironment -ContainerId $id -ExpectedImageId ('sha256:'+('d'*64)) -ExpectedOwnerRecordSha $owner -References @('GEMINI_API_KEY') -Docker $fakeDocker;throw 'UNEXPECTED_ACCEPT' } catch { Assert-Test 'foreign_image_rejected_before_env_read' ($_.Exception.Message -eq 'FOREIGN_CONTAINER_ENV_REFUSED' -and $script:reads -eq 0) }
} finally { [Environment]::SetEnvironmentVariable('GEMINI_API_KEY',$prior,'Process') }
$nativeDocker=Join-Path (Split-Path $Output -Parent) 'native-public-docker.py'
@'
import sys,json
fmt=sys.argv[sys.argv.index('--format')+1]
if fmt=='{{.Id}}|{{.Image}}|{{json .Config.Labels}}':print('a'*64+'|sha256:'+'b'*64+'|'+json.dumps({'duricare.control':'c'*64}))
elif fmt=='{{json .Config.Env}}':print('["GEMINI_API_KEY=TEST-native-only"]')
else:raise SystemExit('PUBLIC_NATIVE_TEMPLATE_MISMATCH')
'@ | Set-Content -LiteralPath $nativeDocker -Encoding UTF8
$nativeAdapter={param([string[]]$Arguments) & $python -X utf8 $nativeDocker @Arguments; if ($LASTEXITCODE -ne 0) { throw 'PUBLIC_NATIVE_TRANSPORT_REFUSED' } }
try {
    Import-RagLiveOwnedPrivateEnvironment -ContainerId $id -ExpectedImageId $image -ExpectedOwnerRecordSha $owner -References @('GEMINI_API_KEY') -Docker $nativeAdapter
    Assert-Test 'native_ps51_quote_free_metadata_and_exact_env_projection' ([Environment]::GetEnvironmentVariable('GEMINI_API_KEY','Process') -ceq 'TEST-native-only')
    try { Import-RagLiveOwnedPrivateEnvironment -ContainerId $id -ExpectedImageId $image -ExpectedOwnerRecordSha ('d'*64) -References @('GEMINI_API_KEY') -Docker $nativeAdapter;throw 'UNEXPECTED_NATIVE_ACCEPT' } catch { Assert-Test 'native_foreign_owner_refused' ($_.Exception.Message -eq 'FOREIGN_CONTAINER_ENV_REFUSED') }
} finally { [Environment]::SetEnvironmentVariable('GEMINI_API_KEY',$prior,'Process') }
$refs=@('RAG_LIVE_DB_PASSWORD','RAG_LIVE_ADMIN_PASSWORD','RAG_LIVE_JWT_SECRET','RAG_LIVE_PG_PASSWORD');$saved=@{}
foreach ($ref in $refs) { $saved[$ref]=[Environment]::GetEnvironmentVariable($ref,'Process');[Environment]::SetEnvironmentVariable($ref,$null,'Process') }
$global:RagLiveFakeState=@{calls=0;observed=New-Object System.Collections.Generic.List[object];references=$refs}
function global:Invoke-FakePython {
    $global:RagLiveFakeState.calls++;$global:RagLiveFakeState.observed.Add(@($args))
    if ($args -contains 'setup') {
        foreach ($ref in $global:RagLiveFakeState.references) { if ([Environment]::GetEnvironmentVariable($ref,'Process') -cne "TEST-đ'quote`"backtick``line`nnext") { throw 'FAKE_REFERENCE_NOT_EXACT' } }
        throw 'TEST_UNKNOWN_OUTCOME'
    }
    $global:LASTEXITCODE=0
}
function global:Read-Host { param([string]$Prompt,[switch]$AsSecureString) $s=[System.Security.SecureString]::new();foreach($c in "TEST-đ'quote`"backtick``line`nnext".ToCharArray()){$s.AppendChar($c)};$s.MakeReadOnly();return $s }
try {
    $hash=(Get-FileHash -LiteralPath $Packet -Algorithm SHA256).Hash.ToLowerInvariant()
    try { & (Join-Path $tools 'Invoke-RagLive.ps1') -Command setup -Record $Packet -RecordSha $hash -ReadPrivateReferences -Python 'Invoke-FakePython';throw 'UNEXPECTED_SUCCESS' } catch { Assert-Test 'private_refs_exact_unicode_multiline_during_fake_execution' ($_.Exception.Message -eq 'TEST_UNKNOWN_OUTCOME') }
    Assert-Test 'approval_preflight_before_private_prompt' ($global:RagLiveFakeState.calls -eq 3 -and $global:RagLiveFakeState.observed[0] -contains 'check' -and $global:RagLiveFakeState.observed[1] -contains 'authorize')
    foreach ($ref in $refs) { Assert-Test ('restored_fake_reference_'+$ref) ([string]::IsNullOrEmpty([Environment]::GetEnvironmentVariable($ref,'Process'))) }
    $source=Get-Content -LiteralPath (Join-Path $tools 'Invoke-RagLive.ps1') -Raw
    Assert-Test 'bstr_cleanup_present_in_executed_finally' ($source -match 'finally[\s\S]*ZeroFreeBSTR' -and $source -match 'secure.Dispose')
} finally {
    foreach ($ref in $refs) { [Environment]::SetEnvironmentVariable($ref,$saved[$ref],'Process') }
    Remove-Item Function:\Invoke-FakePython -ErrorAction SilentlyContinue;Remove-Item Function:\Read-Host -ErrorAction SilentlyContinue
    Remove-Variable RagLiveFakeState -Scope Global -ErrorAction SilentlyContinue
}
@{status='PASS';powershell=$PSVersionTable.PSVersion.ToString();checks=@($checks);scope='FAKE_ONLY';realEnvRecovery='NOT RUN'} | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $Output -Encoding UTF8

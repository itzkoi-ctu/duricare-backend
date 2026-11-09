# Windows PowerShell 5.1 private HUMAN entrypoint. No key in CLI/history/output.
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][ValidateSet('check','setup','run-stage','preflight','action','status','verify','resume','stop','cancel')][string]$Command,
    [Parameter(Mandatory=$true)][string]$Record,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-f0-9]{64}$')][string]$RecordSha,
    [string]$Action,
    [switch]$ReadPrivateReferences,
    [string]$Python = 'C:/Users/default.LAPTOP-9T9UMS3I/AppData/Local/Programs/Python/Python310/python.exe'
)
$ErrorActionPreference='Stop'
# Verify source/record before asking for a credential. check does no Docker/I/O.
if ($Command -notin @('stop','cancel')) {
    & $Python -X utf8 (Join-Path $PSScriptRoot 'rag_live_real.py') check --record $Record --record-sha $RecordSha
    if ($LASTEXITCODE -ne 0) { throw 'RECORD_CHECK_REFUSED' }
}
if ($Command -notin @('check','status','verify','stop','cancel')) {
    $initialAction=switch ($Command) { 'setup' {'PROVISION'} 'run-stage' {'INIT_BUDGET'} 'preflight' {'PREFLIGHT'} 'status' {'STATUS'} 'resume' {'RESUME'} default {$Action} }
    & $Python -X utf8 (Join-Path $PSScriptRoot 'rag_live_real.py') authorize --record $Record --record-sha $RecordSha --action $initialAction
    if ($LASTEXITCODE -ne 0) { throw 'HUMAN_EXACT_ACTION_APPROVAL_REQUIRED' }
}
$prior=@{}
try {
    if ($ReadPrivateReferences) {
        if ($Command -in @('check','status','verify','stop','cancel')) { throw 'PRIVATE_REFERENCES_NOT_NEEDED' }
        $packet=Get-Content -LiteralPath $Record -Raw -Encoding UTF8 | ConvertFrom-Json
        $purposes=@('database','admin','jwt')
        if ($packet.stageId -eq 'S0') { $purposes+= 'postgres' }
        if ($packet.runtime.limits.providerHttp -gt 0) { $purposes+= 'embedding' }
        foreach ($purpose in $purposes) {
            $taskRef=[string]$packet.runtime.credentials.$purpose
            if ($taskRef -notmatch '^[A-Z][A-Z0-9_]{2,80}$') { throw 'PRIVATE_REFERENCE_NAME' }
            $prior[$taskRef]=[Environment]::GetEnvironmentVariable($taskRef,'Process')
            if ([string]::IsNullOrWhiteSpace($prior[$taskRef])) {
                $secure=Read-Host -Prompt "Private reference $taskRef" -AsSecureString
                $pointer=[IntPtr]::Zero
                try {
                    $pointer=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
                    [Environment]::SetEnvironmentVariable($taskRef,[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer),'Process')
                } finally {
                    if ($pointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
                    if ($null -ne $secure) { $secure.Dispose() }
                }
            }
        }
    }
    $arguments=@('-X','utf8',(Join-Path $PSScriptRoot 'rag_live_real.py'),$Command,'--record',$Record,'--record-sha',$RecordSha)
    if ($Action) { $arguments+=@('--action',$Action) }
    & $Python @arguments
    if ($LASTEXITCODE -ne 0) { throw 'CONTROLLED_COMMAND_REFUSED_SEE_RETAINED_EVIDENCE' }
} finally {
    foreach ($taskRef in $prior.Keys) { [Environment]::SetEnvironmentVariable($taskRef,$prior[$taskRef],'Process') }
}

# Dot-source only in a private HUMAN terminal. Never executed by agent on real env.
function Import-RagLiveOwnedPrivateEnvironment {
    [CmdletBinding()]
    param([Parameter(Mandatory=$true)][string]$ContainerId,
          [Parameter(Mandatory=$true)][string]$ExpectedImageId,
          [Parameter(Mandatory=$true)][string]$ExpectedOwnerRecordSha,
          [Parameter(Mandatory=$true)][string[]]$References,
          [scriptblock]$Docker = { param([string[]]$Arguments) & docker --context desktop-linux @Arguments })
    if ($ContainerId -notmatch '^[a-f0-9]{64}$' -or $ExpectedImageId -notmatch '^sha256:[a-f0-9]{64}$' -or $ExpectedOwnerRecordSha -notmatch '^[a-f0-9]{64}$') { throw 'EXACT_OWNED_IDENTITY_REQUIRED' }
    $allowed=@('RAG_LIVE_DB_PASSWORD','RAG_LIVE_ADMIN_PASSWORD','RAG_LIVE_JWT_SECRET','RAG_LIVE_PG_PASSWORD','GEMINI_API_KEY')
    foreach ($taskRef in $References) { if ($taskRef -notin $allowed) { throw 'PRIVATE_REFERENCE_NOT_ALLOWED' } }
    # Native Windows PowerShell5.1 strips embedded quotes in Go-template arguments.
    $identity=& $Docker -Arguments @('inspect','--format','{{.Id}}|{{.Image}}|{{json .Config.Labels}}',$ContainerId)
    $identityParts=([string]($identity -join '')) -split '\|',3
    if ($identityParts.Count -ne 3) { throw 'FOREIGN_CONTAINER_ENV_REFUSED' }
    $identityLabels=ConvertFrom-Json -InputObject ([string]$identityParts[2])
    if ($identityParts[0] -cne $ContainerId -or $identityParts[1] -cne $ExpectedImageId -or $identityLabels.'duricare.control' -cne $ExpectedOwnerRecordSha) { throw 'FOREIGN_CONTAINER_ENV_REFUSED' }
    # Capture in memory, project exact references, never print the inspect output.
    $raw=& $Docker -Arguments @('inspect','--format','{{json .Config.Env}}',$ContainerId)
    $entries=ConvertFrom-Json -InputObject ([string]($raw -join ''))
    $selected=@{}
    foreach ($entry in $entries) { $parts=$entry -split '=',2; if ($parts.Length -eq 2 -and $parts[0] -cin $References) { if ($selected.ContainsKey($parts[0])) { throw 'DUPLICATE_PRIVATE_REFERENCE' }; $selected[$parts[0]]=$parts[1] } }
    foreach ($taskRef in $References) { if (-not $selected.ContainsKey($taskRef) -or [string]::IsNullOrWhiteSpace($selected[$taskRef])) { throw 'PRIVATE_REFERENCE_MISSING' } }
    foreach ($taskRef in $References) { [Environment]::SetEnvironmentVariable($taskRef,$selected[$taskRef],'Process') }
    $selected.Clear();$raw=$null;$entries=$null
}

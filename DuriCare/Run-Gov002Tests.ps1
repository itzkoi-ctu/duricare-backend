param([string]$Tests='KnowledgeSubmissionIntegrationTest',[string]$Run='package-a',[ValidateSet('test','verify')][string]$Goal='test')
$ErrorActionPreference='Stop'
Set-Location -LiteralPath $PSScriptRoot
if($Run -notmatch '^[a-zA-Z0-9_-]+$'){throw 'Run must be a simple evidence directory name'}
if(Test-Path -LiteralPath '.env'){throw 'Task test workspace must not contain an environment file'}
$env:IOTLAB_TEST_DB_URL='jdbc:postgresql://127.0.0.1:15465/duricare_gov002_test'
$env:IOTLAB_TEST_DB_USERNAME='gov001_owner'
$env:IOTLAB_TEST_DB_PASSWORD='TEST-disposable-only'
$env:IOTLAB_ENABLED='false'
$env:IOTLAB_API_URL='http://127.0.0.1:1/TEST-unused'
$env:IOTLAB_AUTH_URL='http://127.0.0.1:1/TEST-unused'
$env:IOTLAB_USERNAME='TEST-unused'
$env:IOTLAB_PASSWORD='TEST-unused'
$env:IOTLAB_CLIENT_ID='TEST-unused'
$env:KNOWLEDGE_INGEST_ON_STARTUP='false'
$env:AGENTIC_ALERT_INITIAL_DELAY_MS='86400000'
$env:IOTLAB_LIVE_TEST='false'
$env:IOTLAB_RECOVERY_LIVE_TEST='false'
$env:IOTLAB_TIME_WINDOW_DIAGNOSTIC_LIVE_TEST='false'
$env:HARD_ALERT_LIVE_TEST='false'
$env:AGENT_TOOL_DIAGNOSTICS_LIVE_TEST='false'
$env:DURICARE_LIVE_DB_TEST='false'
$env:DURICARE_LIVE_DIAGNOSTIC='false'
$env:EXPERT_BROWSER_VERIFY='false'
# Unreachable placeholder for the development datasource; the guard requires it
# to differ from the disposable datasource before applying the fixture settings.
$env:DB_URL='jdbc:postgresql://127.0.0.1:1/unused_development'
$env:DB_USERNAME='TEST-unused'
$env:DB_PASSWORD='TEST-unused'
$env:SERVER_PORT='0'
$env:GEMINI_API_KEY='TEST-placeholder'
$env:DEEPSEEK_API_KEY='TEST-placeholder'
$env:QDRANT_API_KEY='TEST-placeholder'
$env:MQTT_BROKER_URL='tcp://127.0.0.1:1'
$env:MQTT_USERNAME='TEST-unused'
$env:MQTT_PASSWORD='TEST-unused'
$env:MQTT_TOPIC_FILTER='durian/+/sensors'
$env:TELEGRAM_BOT_TOKEN='TEST-unused'
$env:TELEGRAM_CHAT_ID='TEST-unused'
$taskTarget=Join-Path $PSScriptRoot 'target'
$env:JAVA_TOOL_OPTIONS="-Dfile.encoding=UTF-8 -Djdk.net.unixdomain.tmpdir=$taskTarget"
$taskMavenAgentRoot=Join-Path $env:USERPROFILE '.m2/repository/net/bytebuddy/byte-buddy-agent'
$taskAgent=Join-Path $taskMavenAgentRoot '1.17.8/byte-buddy-agent-1.17.8.jar'
if(-not(Test-Path -LiteralPath $taskAgent)){
 $taskAgent=(Get-ChildItem -LiteralPath $taskMavenAgentRoot -Filter '*.jar' -Recurse | Sort-Object FullName | Select-Object -Last 1).FullName
}
New-Item -ItemType Directory -Force -Path "target/gov-002/$Run" | Out-Null
& mvn -o -B test-compile *> "target/gov-002/$Run/resources.log"
if($LASTEXITCODE -ne 0){Get-Content -LiteralPath "target/gov-002/$Run/resources.log" -Tail 20;exit $LASTEXITCODE}
# Existing governance verifier fixtures require identical LF function bodies.
# Normalize build copies only; preserve the tracked baseline SQL resources.
Get-ChildItem -LiteralPath 'target/classes/db' -Filter '*.sql' | ForEach-Object {
 $taskSql=[IO.File]::ReadAllText($_.FullName).Replace("`r`n","`n")
 [IO.File]::WriteAllText($_.FullName,$taskSql,[Text.UTF8Encoding]::new($false))
}
# Archive this task's previous reports so each run manifest contains fresh XML only.
$taskReportPath=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot 'target/surefire-reports'))
$taskArchivePath=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot "target/gov-002/$Run/reports-before"))
$taskWorkspacePrefix=[IO.Path]::GetFullPath($PSScriptRoot)+[IO.Path]::DirectorySeparatorChar
if(-not $taskReportPath.StartsWith($taskWorkspacePrefix) -or -not $taskArchivePath.StartsWith($taskWorkspacePrefix)){throw 'Unsafe report archive path'}
if(Test-Path -LiteralPath $taskReportPath){
 if(Test-Path -LiteralPath $taskArchivePath){throw 'Evidence run already has archived reports; choose a new run name'}
 Move-Item -LiteralPath $taskReportPath -Destination $taskArchivePath
}
& mvn -o -B "-Dtest=$Tests" "-DargLine=-javaagent:$taskAgent" surefire:test *> "target/gov-002/$Run/maven.log"
$taskCode=$LASTEXITCODE
if($taskCode -eq 0 -and $Goal -eq 'verify'){
 & mvn -o -B -DskipTests verify *> "target/gov-002/$Run/package.log"
 $taskCode=$LASTEXITCODE
}
if(Test-Path 'target/surefire-reports'){
 Copy-Item -Path 'target/surefire-reports/TEST-*.xml' -Destination "target/gov-002/$Run" -Force
}
Get-Content -LiteralPath "target/gov-002/$Run/maven.log" -Tail 35
exit $taskCode

param([string]$Server = "$env:USERPROFILE\Desktop\minecraft",[string]$JavaHome = "$env:USERPROFILE\.jdks\ms-21.0.12.1", [switch]$Art)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$javac=Join-Path $JavaHome 'bin\javac.exe'
$jar=Join-Path $JavaHome 'bin\jar.exe'
if(!(Test-Path $javac)) {$javac='javac'; $jar='jar'}
function Assert-Result { if($LASTEXITCODE -ne 0){throw "Command failed ($LASTEXITCODE)"} }
New-Item -ItemType Directory -Force build\classes,dist | Out-Null
if(!(Test-Path 'bridge\node_modules\NeteaseCloudMusicApi')){ npm ci --prefix bridge --ignore-scripts --no-audit --no-fund; Assert-Result }
if($Art){
 if(!(Test-Path 'tools\node_modules\@resvg')){ npm ci --prefix tools --ignore-scripts --no-audit --no-fund; Assert-Result }
 node tools\art.cjs; Assert-Result
}
$cp=(Get-ChildItem "$Server\libraries" -Recurse -File -Filter '*.jar' | Where-Object Name -Match 'paper-(mojang)?api|adventure-|bungeecord-chat|examination|gson-|guava|snakeyaml' | ForEach-Object FullName) -join ';'
& $javac --release 11 -encoding UTF-8 -classpath $cp -proc:none -d build\classes (Get-ChildItem src\main\java -Filter *.java -Recurse).FullName
Assert-Result
Copy-Item src\main\resources\* build\classes\ -Force
& $jar cfM build\classes\engine.zip -C bridge .
Assert-Result
$hash=(Get-FileHash build\classes\engine.zip -Algorithm SHA256).Hash.Substring(0,12).ToLowerInvariant()
[IO.File]::WriteAllText("$PSScriptRoot\build\classes\engine.id",$hash)
$version=(Select-String -Path src\main\resources\plugin.yml -Pattern '^version:\s+(.+)$').Matches[0].Groups[1].Value.Trim()
& $jar cfM "dist\EchoMusic-$version.jar" -C build\classes .
Assert-Result
Get-Item "dist\EchoMusic-$version.jar" | Format-Table Name,Length

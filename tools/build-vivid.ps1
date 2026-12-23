param([string]$Zig="zig")
$ErrorActionPreference='Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$rev='1564bd332205bb46afee8c643776f833020b94b6'
if(!(Test-Path build/molan/.git)){git clone https://github.com/baiji6/MOLAN-AV3A.git build/molan;git -C build/molan checkout --detach $rev}
if((git -C build/molan rev-parse HEAD) -ne $rev){throw "Unexpected decoder revision"}
$src=Get-Content build/molan/CMakeLists.txt | Where-Object {$_ -match '^    src/.+\.c$'} | ForEach-Object {'build/molan/'+$_.Trim()}
& $Zig cc -O2 -fsigned-char -DAVS3_NO_MAIN=1 -Ibuild/molan/include -Ibuild/molan/src/avs3Decoder/include -Ibuild/molan/src/libavs3_common -Ibuild/molan/src/libavs3_debug -include build/molan/src/api/molan_av3a_quiet.h @src tools/vivid.c -o build/echo-vivid.exe
if($LASTEXITCODE){throw "AV3A build failed"}
$dest="$env:LOCALAPPDATA/EchoMusic/vivid"
New-Item -ItemType Directory -Force $dest | Out-Null
Copy-Item -LiteralPath build/echo-vivid.exe,build/molan/LICENSE,build/molan/NOTICE -Destination $dest -Force

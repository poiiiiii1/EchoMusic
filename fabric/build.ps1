param([switch]$Prepare,[string]$MC="$env:USERPROFILE\Desktop\mc\.minecraft",[string]$Instance='1.21.1-Fabric 0.20.1')
$ErrorActionPreference='Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$Game="$MC\versions\$Instance"
$build="$pwd\build\fabric"
$src="$pwd\fabric"
New-Item -ItemType Directory -Force -Path $build,"$build\classes","$pwd\dist" | Out-Null
$cache="$env:USERPROFILE\.gradle\caches\modules-2\files-2.1"
$java="$env:USERPROFILE\.jdks\ms-21.0.12.1\bin"
function Assert-Ok { if($LASTEXITCODE -ne 0){throw "Build failed ($LASTEXITCODE)"} }
function Fetch-Lib($file,$url){if(!(Test-Path -LiteralPath "$build\$file")){curl.exe -fsSL --retry 2 -o "$build\$file" "$url";Assert-Ok}}
Fetch-Lib 'yarn.jar' 'https://maven.fabricmc.net/net/fabricmc/yarn/1.21.1+build.3/yarn-1.21.1+build.3-v2.jar'
Fetch-Lib 'jlayer.jar' 'https://repo.maven.apache.org/maven2/javazoom/jlayer/1.0.1/jlayer-1.0.1.jar'
Fetch-Lib 'flac.jar' 'https://repo.maven.apache.org/maven2/org/jflac/jflac-codec/1.5.2/jflac-codec-1.5.2.jar'
Fetch-Lib 'aac.jar' 'https://repo.maven.apache.org/maven2/com/tianscar/javasound/jaad/0.9.4/jaad-0.9.4.jar'
if((Get-FileHash "$build/flac.jar").Hash -ne "36BEC99E9D159CDD7419D4C27551697600CB8D65A523DCA008B2F8574FF97A0C" -or
   (Get-FileHash "$build/aac.jar").Hash -ne "22F9FBA52E328BDDA2BB01935C5C32FA0625D31FD557B909B5D138B188C8AFCA"){throw 'Decoder checksum failed'}
Fetch-Lib 'remapper.jar' 'https://maven.fabricmc.net/net/fabricmc/tiny-remapper/0.10.4/tiny-remapper-0.10.4-fat.jar'
$inter=(Get-ChildItem -LiteralPath "$Game\.fabric\remappedJars" -Recurse -Filter 'client-intermediary.jar' | Select-Object -First 1).FullName
if(!$inter){throw 'Start Fabric once before building'}
$api=(Get-ChildItem -LiteralPath "$Game\.fabric\processedMods" -Filter '*.jar' | Where-Object Name -Match '^fabric-(api-base|key-binding-api-v1|lifecycle-events-v1|networking-api-v1|rendering-v1)-' | Sort-Object Name | Group-Object {($_.Name -split '-\d+\.')[0]} | ForEach-Object {$_.Group[0].FullName})
$loader=(Get-ChildItem "$MC\libraries\net\fabricmc\fabric-loader" -Filter 'fabric-loader-*.jar' -Recurse | Sort-Object Name -Descending | Select-Object -First 1).FullName
$libs=(Get-ChildItem "$MC\libraries" -Recurse -File -Filter '*.jar' | Where-Object {$_.Name -match '^(lwjgl(-glfw|-opengl)?-3\.3\.3|gson-2\.10\.1|netty-(buffer|common|transport|codec)-4\.1\.97.Final|guava-32.*|datafixerupper-8.*|brigadier-1\.3.*|authlib-6.*|joml-1\.10\.5|slf4j-api-2.*|fastutil-8.*|jsr305-3.*)\.jar$'} | ForEach-Object FullName)
Push-Location $build
try {
 if(!(Test-Path 'mappings\mappings.tiny')){& "$java\jar.exe" xf yarn.jar mappings/mappings.tiny;Assert-Ok}
 if(!(Test-Path 'named.jar')){
   & "$java\java.exe" -Xmx768M -cp remapper.jar net.fabricmc.tinyremapper.Main $inter named.jar mappings/mappings.tiny intermediary named --ignoreConflicts;Assert-Ok
 }
 if(!(Test-Path 'api.jar')){
   New-Item -ItemType Directory 'api' -Force | Out-Null
   Push-Location api
   foreach($f in $api){& "$java\jar.exe" xf $f net; Assert-Ok}
   Pop-Location
   & "$java\java.exe" -Xmx512M -cp remapper.jar net.fabricmc.tinyremapper.Main api api.jar mappings/mappings.tiny intermediary named $inter --ignoreConflicts;Assert-Ok
 }
 $cp=@("named.jar","api.jar","jlayer.jar","flac.jar","aac.jar",$loader)+$libs
 if($Prepare){return}
 Get-ChildItem -LiteralPath classes -Recurse -File -Filter "*.class" | Remove-Item
 & "$java\javac.exe" '-J-Duser.language=en' -proc:none --release 21 -encoding UTF-8 -cp ($cp -join ';') -d classes (Get-ChildItem "$src\src" -Recurse -Filter '*.java').FullName
 Assert-Ok
 if(Test-Path -LiteralPath "$build\prod.jar"){Remove-Item -LiteralPath "$build\prod.jar"}
 & "$java\java.exe" -Xmx512M -cp remapper.jar net.fabricmc.tinyremapper.Main classes prod.jar mappings/mappings.tiny named intermediary named.jar api.jar --ignoreConflicts;Assert-Ok
 New-Item -ItemType Directory 'audio' -Force | Out-Null
 Push-Location audio
 & "$java\jar.exe" xf ..\jlayer.jar javazoom/jl/decoder;Assert-Ok
 & "$java\jar.exe" xf ..\flac.jar org/jflac;Assert-Ok
 & "$java\jar.exe" xf ..\aac.jar net/sourceforge/jaad;Assert-Ok
 Pop-Location
 & "$java\jar.exe" uf prod.jar -C audio javazoom -C audio org/jflac -C audio net/sourceforge/jaad -C "$src\resources" .;Assert-Ok
 $version=(Get-Content "$src\resources\fabric.mod.json" -Raw | ConvertFrom-Json).version
 Copy-Item prod.jar "..\..\dist\EchoMusic-Fabric-1.21.1-$version.jar" -Force
}finally{Pop-Location}

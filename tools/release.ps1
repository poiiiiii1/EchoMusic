$ErrorActionPreference='Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$version=(Get-Content fabric/resources/fabric.mod.json -Raw | ConvertFrom-Json).version
$serverVersion=(Select-String -Path src\main\resources\plugin.yml -Pattern '^version:\s+(.+)$').Matches[0].Groups[1].Value.Trim()
$package="$pwd\dist\EchoMusic-$version"
$clients=Get-ChildItem -LiteralPath "dist\Fabric-$version" -File -Filter '*.jar'
$targets=Get-ChildItem -LiteralPath 'build\matrix' -Directory | Where-Object {Test-Path "$($_.FullName)\target.json"}
$paper=Get-Content -LiteralPath "build\paper-checks-$serverVersion.txt"
$paperVersions=@{}
foreach($check in $paper){
 if($check -notmatch '^([\d.]+(?:\.build\.\d+-\w+)?) PASS$'){throw "Paper build check incomplete. $check"}
 $api=$Matches[1]
 $paperVersions[($api -replace '\.build\..+$','')]=$api
}
if($clients.Count -ne $targets.Count){throw 'Fabric outputs do not match the target list'}
New-Item -ItemType Directory -Force "$package\client","$package\server\plugins","$package\licenses" | Out-Null
$lines=@(
 '# Minecraft 版本清单',
 '',
 "本包使用 EchoMusic 服务端 $serverVersion 和 Fabric 模组 $version。请按游戏完整版本号安装模组和对应版本的 Fabric API。",
 '',
 '1.21.1 使用真实的 Paper 和 Fabric 调试实例验证。表中其余版本经过对应游戏和 API 的编译检查。Java 列为 Fabric 客户端最低版本，Paper 的 Java 要求以其构建为准。',
 '',
 '| Minecraft | Fabric API（编译用版本） | 客户端 Java | Paper API 编译检查 |',
 '| --- | --- | --- | --- |'
)
foreach($target in ($targets | Sort-Object { [version]($_.Name+$(if($_.Name.Split('.').Count -eq 2){'.0'})) })){
 $m=Get-Content "$($target.FullName)\target.json" -Raw | ConvertFrom-Json
 $client="dist\Fabric-$version\EchoMusic-Fabric-$($m.id)-$version.jar"
 if(!(Test-Path -LiteralPath $client) -or (Get-Content "$($target.FullName)\result.txt" -Raw).Trim() -ne 'PASS'){
  throw "Missing passing Fabric build for $($m.id)"
 }
 $p=$paperVersions[$m.id]
 if(!$p){$p='未验证此版本的独立构建'}
 $lines+="| $($m.id) | $($m.api) | $($m.java) | $p |"
 Copy-Item -LiteralPath $client -Destination "$package\client" -Force
}
Copy-Item -LiteralPath "dist\EchoMusic-$serverVersion.jar" -Destination "$package\server\plugins" -Force
Copy-Item -LiteralPath README.md -Destination "$package\README.md" -Force
Copy-Item -LiteralPath @('fabric\resources\Apache-2.0.txt','fabric\resources\LGPL-2.0.txt','fabric\resources\THIRD-PARTY.txt') -Destination "$package\licenses" -Force
$sources="$pwd\build\fabric\jlayer-sources.jar"
if(!(Test-Path -LiteralPath $sources)){
 curl.exe -fsSL --retry 2 -o $sources 'https://repo.maven.apache.org/maven2/javazoom/jlayer/1.0.1/jlayer-1.0.1-sources.jar'
 if($LASTEXITCODE){throw 'Could not download JLayer source distribution'}
}
Copy-Item -LiteralPath $sources -Destination "$package\licenses" -Force
foreach($lib in @('org/jflac/jflac-codec/1.5.2/jflac-codec-1.5.2','com/tianscar/javasound/jaad/0.9.4/jaad-0.9.4')){
 $name=($lib.Split('/')[-1])+'-sources.jar'
 if(!(Test-Path "build/fabric/$name")){
  curl.exe -fsSL --retry 2 -o "build/fabric/$name" "https://repo.maven.apache.org/maven2/$lib-sources.jar"
  if($LASTEXITCODE){throw "Could not download $name"}
 }
 Copy-Item -LiteralPath "build/fabric/$name" -Destination "$package/licenses" -Force
}
$lines | Set-Content "$package\版本清单.md" -Encoding utf8NoBOM
Compress-Archive -LiteralPath $package -DestinationPath "$package.zip" -CompressionLevel Optimal -Force
Get-Item -LiteralPath "$package.zip" | Select-Object Name,Length

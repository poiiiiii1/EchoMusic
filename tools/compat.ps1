param([string]$Server="$env:USERPROFILE\Desktop\minecraft")
$ErrorActionPreference='Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$base='https://repo.papermc.io/repository/maven-public'
$libs=(Get-ChildItem "$Server\libraries" -Recurse -File -Filter '*.jar' | Where-Object Name -Match 'adventure-|bungeecord-chat|examination|gson-|guava|snakeyaml' | ForEach-Object FullName) -join ';'
New-Item -ItemType Directory -Path build\compat -Force | Out-Null
$targets=@('1.16.5','1.17','1.17.1','1.18','1.18.1','1.18.2','1.19','1.19.1','1.19.2','1.19.3','1.19.4','1.20','1.20.1','1.20.2','1.20.3','1.20.4','1.20.5','1.20.6','1.21','1.21.1','1.21.3','1.21.4','1.21.5','1.21.6','1.21.7','1.21.8','1.21.9','1.21.10','1.21.11','26.1.1.build.29-alpha','26.1.2.build.74-stable','26.2.build.135-stable','26.3.build.277-stable','26.4.build.71-alpha','26.4.1.build.81-alpha')
foreach($v in $targets){
 try{
 $group=if($v -eq '1.16.5'){'com/destroystokyo/paper'}else{'io/papermc/paper'}
 $ver=if($v.StartsWith('1.')){"$v-R0.1-SNAPSHOT"}else{$v}
 $repo="$base/$group/paper-api/$ver"
 $file="build\compat\$v.jar"
 if(!(Test-Path $file)){
   $id=$ver
   if($ver.EndsWith('SNAPSHOT')){
     [xml]$xml=(curl.exe -fsSL --max-time 12 "$repo/maven-metadata.xml") -join [Environment]::NewLine
     $id=($xml.metadata.versioning.snapshotVersions.snapshotVersion | Where-Object {$_.extension -eq 'jar' -and !$_.classifier} | Select-Object -First 1).value
   }
   curl.exe -fsSL --max-time 20 --output "$file" "$repo/paper-api-$id.jar"
   if($LASTEXITCODE -ne 0){throw 'download failed'}
 }
 $extra=''
 if($v -match '^1\.21\.(9|10|11)$' -or $v.StartsWith('26.')){
   $av=if($v.StartsWith('26.')){'5.2.0'}else{'4.26.1'}
   foreach($part in 'api','key'){
     $artifact="adventure-$part"
     $dest="build\compat\$artifact-$av.jar"
     if(!(Test-Path $dest)){
       curl.exe -fsSL --max-time 12 --output $dest "https://repo.maven.apache.org/maven2/net/kyori/$artifact/$av/$artifact-$av.jar"
       if($LASTEXITCODE -ne 0){throw 'Adventure download failed'}
     }
     $extra+="$dest;"
   }
 }
 $log=& javac '-J-Duser.language=en' -encoding UTF-8 -proc:none --release 11 -cp "$file;$extra$libs" -d "build\compat\$v" (Get-ChildItem src\main\java -Recurse -File -Filter *.java).FullName 2>&1
 if($LASTEXITCODE -eq 0){"$v PASS"}else{"$v FAIL";$log | Select-Object -First 9 | ForEach-Object ToString}
 }catch{"$v unavailable "+$_.Exception.Message.Substring(0,[Math]::Min(70,$_.Exception.Message.Length))}
}

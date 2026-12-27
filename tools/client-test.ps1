param([switch]$Start,[switch]$VanillaMenu,[string]$TestVersion,[switch]$Performance,[switch]$Beta)
$ErrorActionPreference='Stop'
if($Beta -and !$Performance){throw '-Beta requires -Performance'}
Set-Location (Join-Path $PSScriptRoot '..')
$mc="$env:USERPROFILE\Desktop\mc\.minecraft"
$v='1.21.1-Fabric 0.20.1'
$game="$mc\versions\$v"
$d="$pwd\build\qa21"
$version=(Get-Content 'fabric\resources\fabric.mod.json' -Raw | ConvertFrom-Json).version
if($TestVersion){$version=$TestVersion}
$probe='Probe'
$username='EchoTester'
if($VanillaMenu){$d+='-vanilla';$probe='VanillaMenu';$username='EchoMenuQA'}
if($Performance){
 if($VanillaMenu){throw 'Select either -Performance or -VanillaMenu'}
 $d+='-perf';$probe='PerformanceProbe';$username='EchoPerfQA'
 if($Beta){
  $d+='-beta'
  if($version -match '-beta\.(\d+)$' -and $Matches[1] -ne '1'){$d+=$Matches[1]}
 }
}
$jdk="$env:USERPROFILE\.jdks\ms-21.0.12.1\bin"
$profile=Get-Content "$game\$v.json" -Raw -Encoding UTF8 | ConvertFrom-Json
$paths=foreach($l in $profile.libraries){
 if($l.name -match 'natives-|objc-bridge|:linux|:osx|:macos'){continue}
 $file=$l.downloads.artifact.path
 if(!$file){$p=$l.name.Split(':');$file=$p[0].Replace('.','/')+'/'+$p[1]+'/'+$p[2]+'/'+$p[1]+'-'+$p[2]+'.jar'}
 $path="$mc\libraries\$file"
 if(Test-Path -LiteralPath $path){$path}else{Write-Warning "Missing $file"}
}
$cp=($paths+@("$game\$v.jar")) -join ';'
New-Item -ItemType Directory "$d\mods","$d\meta","$d\probe" -Force | Out-Null
Set-Content "$d\isolated-test" 'localhost only'
Copy-Item -LiteralPath "$game\mods\fabric-api-0.116.19+1.21.1.jar" -Destination "$d\mods" -Force
$mod="EchoMusic-Fabric-1.21.1-$version.jar"
Get-ChildItem -LiteralPath "$d\mods" -Filter 'EchoMusic-Fabric-*.jar' | Where-Object Name -ne $mod | ForEach-Object {
 Move-Item -LiteralPath $_.FullName -Destination "$($_.FullName).disabled" -Force
}
$descriptor=Get-Content 'tests\fabric\mod.json' -Raw | ConvertFrom-Json
$sources=@("tests\fabric\$probe.java")
if($Performance){
 $descriptor.entrypoints.client=@('cn.echo.fabric.PerformanceProbe')
 # Build a test-only copy of the current screen with foreground timing in a hidden window.
 # The normal player JAR remains untouched, including its renderer and frame limit.
 $screen=Get-Content 'fabric\src\cn\echo\fabric\PlayerScreen.java' -Raw -Encoding UTF8
 $focus='GLFW.glfwGetWindowAttrib(client.getWindow().getHandle(),GLFW.GLFW_FOCUSED)!=0'
 if(!$screen.Contains($focus) -or !$screen.Contains('stamp,interval,im->{') -or !$screen.Contains('surface.paint(ctx,x,y,w,h,opacity);')){throw 'Check the PlayerScreen performance instrumentation'}
 $screen=$screen.Replace('PlayerScreen','PerfScreen').Replace($focus,'true').Replace('stamp,interval,im->{','stamp,interval,im->{ PerformanceProbe.repaint();')
 $cursor='int px=px(mx),py=py(my);'
 if(!$screen.Contains($cursor)){throw 'Check the PlayerScreen pointer instrumentation'}
 $screen=$screen.Replace($cursor,'int px=PerformanceProbe.pointerX>=0?PerformanceProbe.pointerX:px(mx),py=PerformanceProbe.pointerX>=0?PerformanceProbe.pointerY:py(my);')
 $screen=$screen.Replace('surface.paint(ctx,x,y,w,h,opacity);','surface.paint(ctx,x,y,w,h,opacity); PerformanceProbe.rendered(client);')
 Set-Content "$d\PerfScreen.java" -Value $screen -Encoding utf8NoBOM
 $sources+="$d\PerfScreen.java"
 $sources+="tests\fabric\TabEdges.java"
}
if($VanillaMenu){
 $descriptor.entrypoints.client=@('cn.echo.fabric.VanillaMenu')
 $descriptor.PSObject.Properties.Remove('depends')
}else{
 Copy-Item -LiteralPath "dist\$mod" -Destination "$d\mods" -Force
}
$descriptor | ConvertTo-Json -Depth 5 |Set-Content "$d\meta\fabric.mod.json" -Encoding utf8NoBOM
function Check-Exit {if($LASTEXITCODE){throw 'QA build error'}}
& "$jdk\javac.exe" '-J-Duser.language=en' -proc:none -encoding UTF-8 -cp "build\fabric\named.jar;build\fabric\api.jar;build\fabric\classes;$cp" -d "$d\probe" $sources
Check-Exit
if(Test-Path -LiteralPath "$d\mods\probe.jar"){Remove-Item -LiteralPath "$d\mods\probe.jar"}
& "$jdk\java.exe" -Xmx400M -cp build\fabric\remapper.jar net.fabricmc.tinyremapper.Main "$d\probe" "$d\mods\probe.jar" build\fabric\mappings\mappings.tiny named intermediary build\fabric\named.jar build\fabric\api.jar build\fabric\classes --ignoreConflicts
Check-Exit
& "$jdk\jar.exe" uf "$d\mods\probe.jar" -C "$d\meta" fabric.mod.json
Check-Exit
if(!$Start){return}
Set-Content "$d\options.txt" -Encoding utf8NoBOM -Value @('version:3955','lang:zh_cn','renderDistance:3','simulationDistance:5','maxFps:260','guiScale:2','pauseOnLostFocus:false','soundCategory_master:0.0','onboardAccessibility:false','skipMultiplayerWarning:true','tutorialStep:none','enableVsync:false')
Set-Content "$d\checks.log" -Value ''
$arg=@('-Xmx1000M','-Xms128M','-XX:ActiveProcessorCount=4','-Djava.awt.headless=true','-Dfile.encoding=UTF-8',"-Djava.library.path=$game\$v-natives",'-cp',$cp,'net.fabricmc.loader.impl.launch.knot.KnotClient','--username',$username,'--version','FabricTest','--gameDir',$d,'--assetsDir',"$mc\assets",'--assetIndex','17','--accessToken','0','--width','1350','--height','840')
if($Performance){
 $arg[$arg.IndexOf('--width')+1]='1840'
 $arg[$arg.IndexOf('--height')+1]='1152'
 if($Beta){$arg=@('-Dechomusic.qa.beta=true')+$arg}
}
$a=($arg | ForEach-Object {'"'+$_+'"'}) -join ' '
$p=Start-Process -FilePath "$jdk\java.exe" -WorkingDirectory $d -ArgumentList $a -WindowStyle Hidden -PassThru -RedirectStandardOutput "$d\qa.out" -RedirectStandardError "$d\qa.err"
"QA pid $($p.Id)"

param([string]$MC="$env:USERPROFILE\Desktop\mc\.minecraft")
$ErrorActionPreference='Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$gson=(Get-ChildItem -Path "$MC\libraries" -Recurse -File -Filter 'gson-2.10.1.jar' | Select-Object -First 1).FullName
$cp="build/test;fabric/resources;build/fabric/audio;$gson"
$files=Get-ChildItem fabric/src -Recurse -Filter '*.java' | Where-Object Name -NotMatch '^(PlayerScreen|EchoClient|Surface|Wire|GpuMenu|MenuAtlas|GlassRenderer)\.java$'
& javac -encoding UTF-8 -cp $cp -d build/test $files.FullName tests/ClientTest.java tests/LayoutTest.java tests/ControlTest.java tests/ArtworkTest.java tests/MotionTest.java tests/IconShapeTest.java tests/SeekTest.java tests/AudioSeekTest.java tests/HudTest.java tests/MenuBench.java tests/ScaleBench.java
if($LASTEXITCODE){throw 'Test compile failed'}
& java '-Djava.awt.headless=true' -cp $cp cn.echo.fabric.ClientTest
if($LASTEXITCODE){throw 'UI regression'}
foreach($test in 'LayoutTest','ControlTest','ArtworkTest','MotionTest','IconShapeTest','SeekTest','AudioSeekTest','HudTest'){
    & java '-Djava.awt.headless=true' -cp $cp "cn.echo.fabric.$test"
    if($LASTEXITCODE){throw "$test regression"}
}
& java '-Djava.awt.headless=true' -cp $cp cn.echo.fabric.MenuBench
if($LASTEXITCODE){throw 'Menu benchmark failed'}
& java '-Djava.awt.headless=true' -cp $cp cn.echo.fabric.ScaleBench
if($LASTEXITCODE){throw 'Lyric benchmark failed'}

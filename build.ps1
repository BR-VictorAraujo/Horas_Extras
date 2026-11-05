<#
.SYNOPSIS
  Compila, testa e empacota o Horas Extras para Windows.

.DESCRIPTION
  1. Compila o código Java e copia a interface web (src/main/resources).
  2. Executa os testes automatizados (interrompe se algum falhar).
  3. Gera o ícone, o JAR e, com jpackage, o executável com o Java embutido.
  4. Gera o instalador (Inno Setup 6) e a versão portátil (.zip) em release\<versão>\.

  Requisitos apenas na máquina de build: JDK 21+ (com jpackage) e Inno Setup 6.
  Os usuários finais NÃO precisam de Java.

.EXAMPLE
  .\build.ps1                 # build completo
  .\build.ps1 -SkipInstaller  # gera só o executável e o zip
  .\build.ps1 -Dev            # compila, testa e inicia o servidor local para desenvolvimento
#>
param(
  [switch]$SkipInstaller,
  [switch]$SkipTests,
  [switch]$Dev
)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$Version = '2.0.0'
$Name    = 'HorasExtras'
$Build   = Join-Path $PSScriptRoot 'build'
$Out     = Join-Path $PSScriptRoot "release\$Version"

function Step($msg) { Write-Host "`n==> $msg" -ForegroundColor Green }
function Run($exe, [string[]]$argv) {
  # mensagens em stderr (logs) não devem interromper o build; vale apenas o código de saída
  $ErrorActionPreference = 'Continue'
  & $exe @argv 2>&1 | ForEach-Object { "$_" }
  if ($LASTEXITCODE -ne 0) { throw "Falhou: $exe $($argv -join ' ')" }
}

if (-not (Get-Command javac -ErrorAction SilentlyContinue)) { throw 'JDK não encontrado no PATH (javac).' }
# localiza o JDK completo (o javac do PATH pode ser apenas um atalho em "javapath")
$jdkBin = @(
  $(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin' }),
  $(if (Get-Command jpackage -ErrorAction SilentlyContinue) { Split-Path (Get-Command jpackage).Source })
) + (Get-ChildItem "$env:ProgramFiles\Java", "$env:ProgramFiles\Eclipse Adoptium" -Directory -ErrorAction SilentlyContinue |
     Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName 'bin' }) |
  Where-Object { $_ -and (Test-Path (Join-Path $_ 'jpackage.exe')) } | Select-Object -First 1
if (-not $jdkBin) { throw 'jpackage não encontrado. Instale um JDK 21+ ou defina JAVA_HOME.' }
$jpackage = Join-Path $jdkBin 'jpackage.exe'
$jar      = Join-Path $jdkBin 'jar.exe'

Step 'Limpando build'
if (Test-Path $Build) { Remove-Item $Build -Recurse -Force }
New-Item -ItemType Directory -Force "$Build\classes", "$Build\test", "$Build\input" | Out-Null

Step 'Compilando'
$sources = Get-ChildItem src\main\java -Recurse -Filter *.java | ForEach-Object FullName
Run javac (@('--release', '21', '-encoding', 'UTF-8', '-Xlint:-serial', '-d', "$Build\classes") + $sources)
Copy-Item src\main\resources\* "$Build\classes" -Recurse -Force

if (-not $SkipTests) {
  Step 'Executando testes'
  $tests = Get-ChildItem src\test\java -Recurse -Filter *.java | ForEach-Object FullName
  Run javac (@('-encoding', 'UTF-8', '-cp', "$Build\classes", '-d', "$Build\test") + $tests)
  Run java @('-Dstdout.encoding=UTF-8', '-cp', "$Build\classes;$Build\test", 'horasextras.AllTests')
}

if ($Dev) {
  Step 'Iniciando em modo desenvolvimento (interface lida direto de src\main\resources)'
  & java -cp "$Build\classes;src\main\resources" horasextras.App
  return
}

Step 'Gerando ícone e JAR'
Run java @('-cp', "$Build\classes", 'horasextras.desktop.Logo', "$Build\icon.ico", "$Build\logo.png")
Run $jar @('--create', '--file', "$Build\input\$Name.jar", '--main-class', 'horasextras.App', '-C', "$Build\classes", '.')

Step 'Gerando executável com Java embutido (jpackage)'
Run $jpackage @(
  '--type', 'app-image',
  '--name', $Name,
  '--app-version', $Version,
  '--vendor', 'Horas Extras',
  '--description', 'Apontamento pessoal de horas extras',
  '--input', "$Build\input",
  '--main-jar', "$Name.jar",
  '--main-class', 'horasextras.App',
  '--icon', "$Build\icon.ico",
  '--dest', "$Build\image",
  '--add-modules', 'java.base,java.desktop,java.logging,jdk.httpserver,jdk.localedata',
  '--jlink-options', '--strip-debug --no-man-pages --no-header-files --strip-native-commands --include-locales=en,pt',
  '--java-options', '-Xmx256m',
  '--java-options', '-Dfile.encoding=UTF-8'
)
$image = Join-Path $Build "image\$Name"

New-Item -ItemType Directory -Force $Out | Out-Null

Step 'Gerando versão portátil (.zip)'
$zip = Join-Path $Out "$Name-$Version-portatil.zip"
if (Test-Path $zip) { Remove-Item $zip -Force }
Compress-Archive -Path $image -DestinationPath $zip -CompressionLevel Optimal

if (-not $SkipInstaller) {
  Step 'Gerando instalador (Inno Setup)'
  $iscc = @(
    (Get-Command iscc.exe -ErrorAction SilentlyContinue).Source,
    "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe",
    "$env:ProgramFiles\Inno Setup 6\ISCC.exe",
    "$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe"
  ) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
  if (-not $iscc) {
    Write-Warning 'Inno Setup 6 não encontrado: instalador não gerado (a versão portátil está disponível).'
  } else {
    Run $iscc @('/Q', "/DAppVersion=$Version", "/DSourceDir=$image", "/DOutputDir=$Out", "/DIconFile=$Build\icon.ico", 'installer\HorasExtras.iss')
  }
}

Step 'Concluído'
Get-ChildItem $Out | Select-Object Name, @{ n = 'Tamanho (MB)'; e = { [math]::Round($_.Length / 1MB, 1) } } | Format-Table -AutoSize

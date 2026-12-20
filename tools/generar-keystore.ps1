# Genera el keystore de firma fija de DecoTDT en tu PC y el fichero
# base64 para pegarlo como secreto de GitHub. Nada sale de tu PC:
# las claves las eliges tu y no se comparten con nadie.
# Uso: powershell -ExecutionPolicy Bypass -File .\generar-keystore.ps1
# Requiere un JDK (keytool): Temurin 17 o el de Android Studio.

$ErrorActionPreference = 'Stop'

# Localizar keytool
$keytool = $null
$cmd = Get-Command keytool -ErrorAction SilentlyContinue
if ($cmd) { $keytool = $cmd.Source }
if (-not $keytool -and $env:JAVA_HOME) {
    $candidato = Join-Path $env:JAVA_HOME 'bin\keytool.exe'
    if (Test-Path $candidato) { $keytool = $candidato }
}
if (-not $keytool) {
    $rutas = @(
        "$env:ProgramFiles\Android\Android Studio\jbr\bin\keytool.exe",
        "$env:LOCALAPPDATA\Programs\Android Studio\jbr\bin\keytool.exe"
    )
    foreach ($r in $rutas) { if (Test-Path $r) { $keytool = $r; break } }
}
if (-not $keytool) {
    Write-Host 'No encuentro keytool. Instala un JDK 17 (p. ej. Eclipse Temurin) y repite.'
    exit 1
}
Write-Host "keytool: $keytool"

if (Test-Path .\decotdt.jks) {
    Write-Host 'Ya existe decotdt.jks en esta carpeta. No lo sobrescribo:'
    Write-Host 'si es el bueno, reutilizalo; si no, muevelo y repite.'
    exit 1
}

$alias = 'decotdt'
$passStore = Read-Host 'Clave del keystore (minimo 6 caracteres)' -AsSecureString
$passKey   = Read-Host 'Clave de la clave (puede ser la misma)' -AsSecureString
$planaStore = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($passStore))
$planaKey = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
    [Runtime.InteropServices.Marshal]::SecureStringToBSTR($passKey))

& $keytool -genkeypair -v -keystore .\decotdt.jks -alias $alias `
    -keyalg RSA -keysize 2048 -validity 10000 `
    -storepass $planaStore -keypass $planaKey `
    -dname 'CN=DecoTDT, O=Personal, C=ES'
if ($LASTEXITCODE -ne 0) { Write-Host 'keytool fallo.'; exit 1 }

[Convert]::ToBase64String([IO.File]::ReadAllBytes('.\decotdt.jks')) |
    Set-Content -NoNewline .\decotdt-keystore-base64.txt

Write-Host ''
Write-Host 'Hecho. Ahora en GitHub: repo DecoTDT > Settings > Secrets and'
Write-Host 'variables > Actions > New repository secret, y crea estos 4:'
Write-Host '  DECO_KEYSTORE_BASE64    -> contenido de decotdt-keystore-base64.txt'
Write-Host '  DECO_KEYSTORE_PASSWORD  -> la clave del keystore que acabas de poner'
Write-Host '  DECO_KEY_ALIAS          -> decotdt'
Write-Host '  DECO_KEY_PASSWORD       -> la clave de la clave'
Write-Host ''
Write-Host 'Guarda decotdt.jks y las claves en un sitio seguro (gestor de'
Write-Host 'contrasenas): si se pierden, no se podra actualizar la app'
Write-Host 'instalada y tocara desinstalar. No subas el .jks a ningun repo.'

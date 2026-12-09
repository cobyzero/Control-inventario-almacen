param(
    [string]$PostgresBin = 'C:\Program Files\PostgreSQL\18\bin',
    [int]$PuertoDb = 15439,
    [int]$PuertoApi = 18081,
    [int]$PuertoWeb = 14201,
    [switch]$Publicacion
)
$ErrorActionPreference = 'Stop'
$raiz = Split-Path $PSScriptRoot -Parent
$reporte = Join-Path $raiz 'reports/integrales'
$temporal = Join-Path ([IO.Path]::GetTempPath()) ('sgai-pruebas-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $reporte, $temporal | Out-Null
$base = Join-Path $temporal 'postgres'
$api = $null
$web = $null
$postgresIniciado = $false
function Esperar-Http([string]$Url) {
    for ($intento = 0; $intento -lt 90; $intento++) {
        try {
            $respuesta = Invoke-WebRequest $Url -TimeoutSec 3
            if ($respuesta.StatusCode -eq 200) { return }
        } catch { Start-Sleep -Seconds 2 }
    }
    throw "No arranco $Url. Revise reports/integrales."
}
try {
    & "$PostgresBin/initdb.exe" -D $base -U sgai -A trust --encoding=UTF8 *> "$reporte/initdb.log"
    if ($LASTEXITCODE -ne 0) { throw 'Fallo initdb' }
    & "$PostgresBin/pg_ctl.exe" -D $base -l "$reporte/postgres.log" -o "-h 127.0.0.1 -p $PuertoDb" -w start
    if ($LASTEXITCODE -ne 0) { throw 'Fallo PostgreSQL de pruebas' }
    $postgresIniciado = $true
    & "$PostgresBin/createdb.exe" -h 127.0.0.1 -p $PuertoDb -U sgai sgai_pruebas
    if ($LASTEXITCODE -ne 0) { throw 'Fallo creacion de base de pruebas' }
    $env:SGAI_DB_URL = "jdbc:postgresql://127.0.0.1:$PuertoDb/sgai_pruebas"
    $env:SGAI_DB_USER = 'sgai'
    $env:SGAI_DB_PASSWORD = 'solo-pruebas'
    $env:SGAI_CAPTCHA_ENABLED = 'false'
    $env:SGAI_LOGIN_POR_MINUTO = '60'
    $env:SGAI_CORS_ORIGINS = "http://127.0.0.1:$PuertoWeb"
    $clave = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Fill($clave)
    $env:SGAI_MFA_KEY = [Convert]::ToBase64String($clave)
    $api = Start-Process java -WindowStyle Hidden -PassThru -WorkingDirectory "$raiz/backend" -ArgumentList @(
        '-jar', 'target/sgai.jar', '--spring.profiles.active=dev', '--server.address=127.0.0.1',
        "--server.port=$PuertoApi", '--spring.config.import=') -RedirectStandardOutput "$reporte/api.log" -RedirectStandardError "$reporte/api-error.log"
    Esperar-Http "http://127.0.0.1:$PuertoApi/actuator/health"
    $env:SGAI_E2E_API = "http://127.0.0.1:$PuertoApi/api/v1"
    & python "$raiz/backend/src/test/resources/prueba-funcional-e2e.py" *> "$reporte/api-pruebas.log"
    if ($LASTEXITCODE -ne 0) { throw 'Fallo suite funcional API' }
    if ($Publicacion) {
        Stop-Process -Id $api.Id
        $api.WaitForExit()
        $estaticos = Join-Path $raiz 'backend/target/classes/static'
        New-Item -ItemType Directory -Force $estaticos | Out-Null
        Copy-Item "$raiz/frontend/dist/frontend/browser/*" $estaticos -Recurse -Force
        $env:SGAI_RENDER_JDBC_URL = $env:SGAI_DB_URL
        $env:SGAI_RENDER_ADMIN_PASSWORD = $env:SGAI_MFA_KEY
        $env:SGAI_RENDER_JWT_A = $env:SGAI_MFA_KEY
        $env:SGAI_RENDER_JWT_B = $env:SGAI_MFA_KEY
        $env:RENDER_EXTERNAL_HOSTNAME = "127.0.0.1:$PuertoApi"
        $api = Start-Process java -WindowStyle Hidden -PassThru -WorkingDirectory "$raiz/backend" -ArgumentList @(
            '-cp', 'target/classes;target/dependency/*', 'pe.cid.sgai.SgaiApplication',
            '--spring.profiles.active=dev,render', '--server.address=127.0.0.1', "--server.port=$PuertoApi",
            '--spring.config.import=', '--sgai.captcha.enabled=false') -RedirectStandardOutput "$reporte/publicacion.log" -RedirectStandardError "$reporte/publicacion-error.log"
        Esperar-Http "http://127.0.0.1:$PuertoApi/actuator/health"
        $PuertoWeb = $PuertoApi
    } else {
    # Archivo JSON generado sin interpolacion de instrucciones de shell.
    $proxy = Join-Path $temporal 'proxy.json'
    @{ '/api' = @{ target = "http://127.0.0.1:$PuertoApi"; secure = $false }; '/actuator' = @{ target = "http://127.0.0.1:$PuertoApi"; secure = $false } } |
        ConvertTo-Json | Set-Content $proxy -Encoding utf8
    $web = Start-Process node -WindowStyle Hidden -PassThru -WorkingDirectory "$raiz/frontend" -ArgumentList @(
        'node_modules/@angular/cli/bin/ng.js', 'serve', '--host', '127.0.0.1', '--port', $PuertoWeb,
        '--proxy-config', ('"' + $proxy + '"')) -RedirectStandardOutput "$reporte/web.log" -RedirectStandardError "$reporte/web-error.log"
    }
    Esperar-Http "http://127.0.0.1:$PuertoWeb/login"
    $env:SGAI_E2E_WEB = "http://127.0.0.1:$PuertoWeb"
    $env:SGAI_E2E_USUARIO = 'admin'
    $env:SGAI_E2E_PASSWORD = 'Inventario#2026'
    & python "$raiz/frontend/e2e/selenium_mfa.py" *> "$reporte/selenium.log"
    if ($LASTEXITCODE -ne 0) { throw 'Fallo Selenium' }
    Get-Content "$reporte/api-pruebas.log" -Tail 3
    Get-Content "$reporte/selenium.log" -Tail 5
} finally {
    if ($web -and -not $web.HasExited) { Stop-Process -Id $web.Id }
    if ($api -and -not $api.HasExited) { Stop-Process -Id $api.Id }
    if ($postgresIniciado) { & "$PostgresBin/pg_ctl.exe" -D $base -m fast -w stop }
    Write-Output "Evidencia: $reporte. Base desechable detenida: $base"
}

# Use -Local para ingresar el token sin dejarlo en el historial de la terminal.
param(
    [ValidatePattern('^[A-Za-z0-9_.:-]+$')]
    [string]$ClaveProyecto = 'sgai-cid',
    [switch]$Local,
    [switch]$SoloResultados
)
$ErrorActionPreference = 'Stop'
$hostAnterior = $env:SONAR_HOST_URL
$tokenAnterior = $env:SONAR_TOKEN
$tokenSeguro = $null
$raiz = Split-Path $PSScriptRoot -Parent
Push-Location $raiz
try {
    if ($Local) {
        $env:SONAR_HOST_URL = 'http://localhost:9000'
        $tokenSeguro = Read-Host "Pegue el token de análisis del proyecto $ClaveProyecto" -AsSecureString
        $env:SONAR_TOKEN = [System.Net.NetworkCredential]::new('', $tokenSeguro).Password.Trim()
    }
    if (-not $env:SONAR_HOST_URL -or -not $env:SONAR_TOKEN) {
        throw 'Use -Local o configure SONAR_HOST_URL y SONAR_TOKEN con permiso de análisis.'
    }
    New-Item -ItemType Directory -Force reports | Out-Null
    if (-not $SoloResultados) {
        & npx.cmd --yes '@sonar/scan@5.1.0' "-Dsonar.projectKey=$ClaveProyecto" *> reports/sonar-scanner.log
        $codigo = $LASTEXITCODE
        Get-Content reports/sonar-scanner.log -Tail 16
        if ($codigo -ne 0 -and -not (Select-String -LiteralPath reports/sonar-scanner.log -SimpleMatch 'QUALITY GATE STATUS: FAILED' -Quiet)) {
            throw 'SonarScanner terminó antes de verificar el Quality Gate. Revise reports/sonar-scanner.log.'
        }
    }
    $claveUrl = [Uri]::EscapeDataString($ClaveProyecto)
    $headers = @{ Authorization = 'Bearer ' + $env:SONAR_TOKEN }
    $base = $env:SONAR_HOST_URL.TrimEnd('/')
    $gate = Invoke-RestMethod "$base/api/qualitygates/project_status?projectKey=${claveUrl}" -Headers $headers
    $gate | ConvertTo-Json -Depth 12 | Set-Content reports/sonar-quality-gate.json -Encoding utf8
    Write-Host "Quality Gate: $($gate.projectStatus.status)"
    $gate.projectStatus.conditions |
        Format-Table metricKey, status, actualValue, comparator, errorThreshold
    $metricas = Invoke-RestMethod "$base/api/measures/component?component=${claveUrl}&metricKeys=bugs,vulnerabilities,security_hotspots,code_smells,coverage,duplicated_lines_density,ncloc" -Headers $headers
    $metricas | ConvertTo-Json -Depth 12 | Set-Content reports/sonar-metricas.json -Encoding utf8
    $incidencias = Invoke-RestMethod "$base/api/issues/search?componentKeys=${claveUrl}&types=VULNERABILITY,BUG&resolved=false&ps=100" -Headers $headers
    $incidencias | ConvertTo-Json -Depth 20 | Set-Content reports/sonar-incidencias.json -Encoding utf8
    $metricas.component.measures | Format-Table metric, value
    if (@($gate.projectStatus.conditions).Count -eq 0) {
        throw 'El Quality Gate no tiene condiciones evaluadas. No constituye evidencia de aprobacion.'
    }
    if ($gate.projectStatus.status -ne 'OK') {
        throw 'El analisis termino, pero el Quality Gate no aprobo. Consulte reports/sonar-quality-gate.json.'
    }
} finally {
    if ($Local) {
        $env:SONAR_HOST_URL = $hostAnterior
        $env:SONAR_TOKEN = $tokenAnterior
        if ($tokenSeguro) { $tokenSeguro.Dispose() }
    }
    Pop-Location
}

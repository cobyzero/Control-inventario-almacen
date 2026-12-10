# No necesita GitHub. Configure SONAR_HOST_URL y SONAR_TOKEN en el entorno.
$ErrorActionPreference = 'Stop'
if (-not $env:SONAR_HOST_URL -or -not $env:SONAR_TOKEN) {
    throw 'Configure SONAR_HOST_URL y SONAR_TOKEN con permiso de analisis.'
}
$raiz = Split-Path $PSScriptRoot -Parent
Push-Location $raiz
try {
    New-Item -ItemType Directory -Force reports | Out-Null
    & npx.cmd --yes '@sonar/scan@5.1.0' *> reports/sonar-scanner.log
    $codigo = $LASTEXITCODE
    $headers = @{ Authorization = 'Bearer ' + $env:SONAR_TOKEN }
    $base = $env:SONAR_HOST_URL.TrimEnd('/')
    $gate = Invoke-RestMethod "$base/api/qualitygates/project_status?projectKey=sgai-cid" -Headers $headers
    $gate | ConvertTo-Json -Depth 12 | Set-Content reports/sonar-quality-gate.json -Encoding utf8
    $metricas = Invoke-RestMethod "$base/api/measures/component?component=sgai-cid&metricKeys=bugs,vulnerabilities,security_hotspots,code_smells,coverage,duplicated_lines_density,ncloc" -Headers $headers
    $metricas | ConvertTo-Json -Depth 12 | Set-Content reports/sonar-metricas.json -Encoding utf8
    $incidencias = Invoke-RestMethod "$base/api/issues/search?componentKeys=sgai-cid&types=VULNERABILITY,BUG&resolved=false&ps=100" -Headers $headers
    $incidencias | ConvertTo-Json -Depth 20 | Set-Content reports/sonar-incidencias.json -Encoding utf8
    Get-Content reports/sonar-scanner.log -Tail 8
    $metricas.component.measures | Format-Table metric, value
    if (@($gate.projectStatus.conditions).Count -eq 0) {
        throw 'El Quality Gate no tiene condiciones evaluadas. No constituye evidencia de aprobacion.'
    }
    if ($codigo -ne 0 -or $gate.projectStatus.status -ne 'OK') {
        throw 'El analisis termino, pero el Quality Gate no aprobo. Consulte reports/sonar-quality-gate.json.'
    }
} finally { Pop-Location }

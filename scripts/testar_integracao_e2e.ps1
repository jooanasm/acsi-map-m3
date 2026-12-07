# =============================================================================
# Script de Teste Integrado Ponta a Ponta (Fase 1 - MAP / acsi-map-m3)
# Executa contra a stack local iniciada com:
#   docker compose --profile app up --build -d
# =============================================================================

$ErrorActionPreference = "Stop"

$RepoRoot = Split-Path -Parent $PSScriptRoot
$PassCount = 0
$FailCount = 0

function Assert-Condition {
    param(
        [bool]$Condition,
        [string]$Message
    )
    if ($Condition) {
        Write-Host "[PASS] $Message" -ForegroundColor Green
        $script:PassCount++
    } else {
        Write-Host "[FAIL] $Message" -ForegroundColor Red
        $script:FailCount++
    }
}

function Invoke-Http {
    param(
        [string]$Method,
        [string]$Uri,
        [hashtable]$Headers = @{},
        [string]$Body = $null,
        [string]$ContentType = "text/plain; charset=utf-8"
    )
    try {
        $params = @{
            Method      = $Method
            Uri         = $Uri
            Headers     = $Headers
            UseBasicParsing = $true
        }
        if ($Method -ne "GET" -and -not [string]::IsNullOrEmpty($Body)) {
            $params["Body"] = [System.Text.Encoding]::UTF8.GetBytes($Body)
            $params["ContentType"] = $ContentType
        }
        $resp = Invoke-WebRequest @params
        return [PSCustomObject]@{
            StatusCode = [int]$resp.StatusCode
            Content    = $resp.Content
        }
    } catch {
        $httpResp = $_.Exception.Response
        if ($null -ne $httpResp) {
            $reader = New-Object System.IO.StreamReader($httpResp.GetResponseStream())
            $errBody = $reader.ReadToEnd()
            return [PSCustomObject]@{
                StatusCode = [int]$httpResp.StatusCode
                Content    = $errBody
            }
        }
        throw
    }
}

Write-Host "`n=== 1. Verificar endpoints de saude dos servicos ===" -ForegroundColor Cyan
$rN1 = Invoke-Http -Method GET -Uri "http://localhost:8081/api/ingest/fontes"
Assert-Condition ($rN1.StatusCode -eq 200) "n1-ingestao (8081) ativo -> HTTP $($rN1.StatusCode)"

$rSim = Invoke-Http -Method GET -Uri "http://localhost:8082/api/simulador/estado"
Assert-Condition ($rSim.StatusCode -eq 200) "simulador-eventos (8082) ativo -> HTTP $($rSim.StatusCode)"

$rN3 = Invoke-Http -Method GET -Uri "http://localhost:8083/api/distribuicao/estado"
Assert-Condition ($rN3.StatusCode -eq 200) "n3-distribuicao (8083) ativo -> HTTP $($rN3.StatusCode)"

$rNap = Invoke-Http -Method GET -Uri "http://localhost:8089/api/nap/conjuntos"
Assert-Condition ($rNap.StatusCode -eq 200) "nap-simulado (8089) ativo -> HTTP $($rNap.StatusCode)"

$rPainel = Invoke-Http -Method GET -Uri "http://localhost:8087/api/acessos/sessao"
Assert-Condition ($rPainel.StatusCode -eq 401) "painel-qualidade (8087) ativo (401 sem token) -> HTTP $($rPainel.StatusCode)"

Write-Host "`n=== 2. Submeter lote CSV (AT-BRAGA) e JSON (AT-B) em INT-01 ===" -ForegroundColor Cyan
$csvBody = Get-Content -Raw -Encoding UTF8 "$RepoRoot\dados-teste\autoridade_a_horarios.csv"
$rCsv = Invoke-Http -Method POST -Uri "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-BRAGA"; "X-Formato" = "CSV"; "X-Lote-Id" = "LOTE-E2E-BRAGA-01" } `
    -Body $csvBody -ContentType "text/csv; charset=utf-8"
Assert-Condition ($rCsv.StatusCode -eq 202 -and $rCsv.Content -match '"totalRegistos":6') "CSV AT-BRAGA aceite (202, 6 registos) -> $($rCsv.Content)"

$jsonBody = Get-Content -Raw -Encoding UTF8 "$RepoRoot\dados-teste\autoridade_b_horarios.json"
$rJson = Invoke-Http -Method POST -Uri "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-B"; "X-Formato" = "JSON" } `
    -Body $jsonBody -ContentType "application/json; charset=utf-8"
Assert-Condition ($rJson.StatusCode -eq 202 -and $rJson.Content -match '"totalRegistos":4') "JSON AT-B aceite (202, 4 registos) -> $($rJson.Content)"

Write-Host "`n=== 3. Testar idempotencia de lote duplicado e fonte desconhecida ===" -ForegroundColor Cyan
$rDup = Invoke-Http -Method POST -Uri "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-B"; "X-Formato" = "JSON" } `
    -Body $jsonBody -ContentType "application/json; charset=utf-8"
Assert-Condition ($rDup.StatusCode -eq 200 -and $rDup.Content -match '"DUPLICADO"') "Reenvio do mesmo lote JSON devolve 200 DUPLICADO -> $($rDup.Content)"

$rIntruso = Invoke-Http -Method POST -Uri "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "INTRUSO"; "X-Formato" = "CSV" } `
    -Body "INTRUSO,L1,V1,P1,08:00:00,08:10:00,41.5,-8.4"
Assert-Condition ($rIntruso.StatusCode -eq 403 -and $rIntruso.Content -match 'REC-001') "Fonte desconhecida recusada com 403 REC-001 -> $($rIntruso.Content)"

Write-Host "`n=== 4. Aguardar processamento P2 -> P3 -> NAP (8s) ===" -ForegroundColor Cyan
Start-Sleep -Seconds 8

$validosStatic = (docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT COUNT(*) FROM registos_validos WHERE tipo_fluxo = 'ESTATICO';").Trim()
Assert-Condition ([int]$validosStatic -eq 5) "PostgreSQL registos_validos (ESTATICO) tem 5 registos (3 AT-BRAGA + 2 AT-B) -> atual: $validosStatic"

$rejCount = (docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT COUNT(*) FROM registos_rejeitados;").Trim()
Assert-Condition ([int]$rejCount -ge 6) "PostgreSQL registos_rejeitados tem >= 6 rejeicoes (3 CSV + 2 JSON + 1 INTRUSO) -> atual: $rejCount"

$rejSample = docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT autoridade_id || ' | ' || codigo_regra || ' | ' || motivo_nao_tecnico FROM registos_rejeitados ORDER BY data_hora_rejeicao ASC;"
Write-Host "Rejeicoes gravadas (linguagem nao tecnica):" -ForegroundColor DarkGray
$rejSample | ForEach-Object { Write-Host "  - $_" -ForegroundColor DarkGray }

$expNetex = (docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT COUNT(*) FROM conjuntos_exportacao WHERE formato = 'NETEX' AND estado_envio = 'CONFIRMADO';").Trim()
Assert-Condition ([int]$expNetex -ge 1) "PostgreSQL conjuntos_exportacao tem conjunto NETEX CONFIRMADO -> atual: $expNetex"

$rNapAfterNetex = Invoke-Http -Method GET -Uri "http://localhost:8089/api/nap/conjuntos"
Assert-Condition ($rNapAfterNetex.Content -match 'NAP-NETEX-') "nap-simulado recebeu conjunto NeTEx -> $($rNapAfterNetex.Content.Length) bytes"

Write-Host "`n=== 5. Simulador (start/stop) + Falha NAP (503) + Retry CH4 (RNF04) ===" -ForegroundColor Cyan
$rNapOff = Invoke-Http -Method POST -Uri "http://localhost:8089/api/nap/estado?ativo=false"
Assert-Condition ($rNapOff.StatusCode -eq 200 -and $rNapOff.Content -match '"napAtivo":false') "nap-simulado colocado em modo falha 503"

$rStart = Invoke-Http -Method POST -Uri "http://localhost:8082/api/simulador/start?numVeiculos=20&numRotas=5&eventosPorSegundo=10&cenario=normal"
Assert-Condition ($rStart.StatusCode -eq 202 -and $rStart.Content -match 'INICIADO') "simulador-eventos arrancado (20 veic, 5 rotas, 10 ev/s)"

Start-Sleep -Seconds 3

$rStop = Invoke-Http -Method POST -Uri "http://localhost:8082/api/simulador/stop"
Assert-Condition ($rStop.StatusCode -eq 200 -and $rStop.Content -match '"emExecucao":false') "simulador-eventos parado -> $($rStop.Content)"

# Emitir tambem 1 evento dados-em-falta para confirmar rejeicao de tempo real
$rSimBad = Invoke-Http -Method POST -Uri "http://localhost:8082/api/simulador/emitir?cenario=dados-em-falta"
Assert-Condition ($rSimBad.StatusCode -eq 202) "Evento sintetico 'dados-em-falta' emitido"

Start-Sleep -Seconds 4

$retryPending = (docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT COUNT(*) FROM conjuntos_exportacao WHERE formato = 'SIRI' AND estado_envio = 'FALHA_RETRY';").Trim()
Assert-Condition ([int]$retryPending -ge 1) "Com NAP desligado (503), conjunto SIRI ficou retido em FALHA_RETRY -> atual: $retryPending"

$rNapOn = Invoke-Http -Method POST -Uri "http://localhost:8089/api/nap/estado?ativo=true"
Assert-Condition ($rNapOn.StatusCode -eq 200 -and $rNapOn.Content -match '"napAtivo":true') "nap-simulado religado (ativo=true)"

Write-Host "A aguardar reenvio automatico da fila CH4/BD (7s)..." -ForegroundColor DarkGray
Start-Sleep -Seconds 7

$siriConfirmed = (docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT COUNT(*) FROM conjuntos_exportacao WHERE formato = 'SIRI' AND estado_envio = 'CONFIRMADO';").Trim()
$stillRetry = (docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT COUNT(*) FROM conjuntos_exportacao WHERE estado_envio = 'FALHA_RETRY';").Trim()
Assert-Condition ([int]$siriConfirmed -ge 1 -and [int]$stillRetry -eq 0) "Reenvio automatico concluido: SIRI CONFIRMADO=$siriConfirmed, FALHA_RETRY restantes=$stillRetry"

$simRej = (docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT COUNT(*) FROM registos_rejeitados WHERE autoridade_id = 'SIMULADOR' AND codigo_regra = 'VAL-SIN-004';").Trim()
Assert-Condition ([int]$simRej -ge 1) "Evento 'dados-em-falta' rejeitado em registos_rejeitados (VAL-SIN-004) -> atual: $simRej"

Write-Host "`n=== 6. Validar INT-04 (GET /api/consumidores/dados com X-Consumer-Key) ===" -ForegroundColor Cyan
$rInt04NoKey = Invoke-Http -Method GET -Uri "http://localhost:8083/api/consumidores/dados"
Assert-Condition ($rInt04NoKey.StatusCode -eq 401) "INT-04 sem X-Consumer-Key devolve 401 -> HTTP $($rInt04NoKey.StatusCode)"

$rInt04BadKey = Invoke-Http -Method GET -Uri "http://localhost:8083/api/consumidores/dados" -Headers @{ "X-Consumer-Key" = "chave-invalida" }
Assert-Condition ($rInt04BadKey.StatusCode -eq 401) "INT-04 com X-Consumer-Key invalida devolve 401 -> HTTP $($rInt04BadKey.StatusCode)"

$rInt04Ok = Invoke-Http -Method GET -Uri "http://localhost:8083/api/consumidores/dados?limite=10" -Headers @{ "X-Consumer-Key" = "key-ecra-paragem-01" }
$int04Obj = $rInt04Ok.Content | ConvertFrom-Json
Assert-Condition ($rInt04Ok.StatusCode -eq 200 -and $int04Obj.consumidorId -eq "CONS-ECRA-PARAGEM" -and $int04Obj.total -gt 0) "INT-04 com X-Consumer-Key valida devolve 200 (consumidor=$($int04Obj.consumidorId), total=$($int04Obj.total))"

Write-Host "`n=== 7. Verificar offsets nos topicos Kafka ===" -ForegroundColor Cyan
foreach ($topic in @("map.ingest.raw", "map.validated.canonical", "map.rejected", "map.export.nap.retry")) {
    $offsets = docker exec map-n4-kafka /opt/kafka/bin/kafka-get-offsets.sh --bootstrap-server localhost:29092 --topic $topic
    $sum = 0
    foreach ($line in $offsets) {
        $parts = $line.Split(":")
        if ($parts.Length -eq 3) { $sum += [int]$parts[2] }
    }
    Assert-Condition ($sum -gt 0) "Topico Kafka '$topic' recebeu mensagens -> total=$sum"
}

Write-Host "`n=========================================" -ForegroundColor Cyan
Write-Host "RESUMO E2E: $PassCount PASS | $FailCount FAIL" -ForegroundColor $(if ($FailCount -eq 0) { "Green" } else { "Red" })
Write-Host "=========================================" -ForegroundColor Cyan
if ($FailCount -gt 0) { exit 1 }

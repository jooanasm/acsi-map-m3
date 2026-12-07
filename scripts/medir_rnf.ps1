# =============================================================================
# Script Formal de Medicao dos RNF01 a RNF08 (T34 - MAP / acsi-map-m3)
# Requer a stack Docker ativa: docker compose --profile app up --build -d
# =============================================================================

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Net.Http

$RepoRoot = Split-Path -Parent $PSScriptRoot
$ComposeFile = Join-Path $RepoRoot "docker-compose.yml"
$Http = New-Object System.Net.Http.HttpClient
$Http.Timeout = [TimeSpan]::FromSeconds(10)

$Resultados = [ordered]@{}

function Get-Percentile {
    param([double[]]$Values, [double]$Percentile)
    if ($null -eq $Values -or $Values.Count -eq 0) { return 0.0 }
    $sorted = $Values | Sort-Object
    $idx = [Math]::Ceiling(($Percentile / 100.0) * $sorted.Count) - 1
    $idx = [Math]::Max(0, [Math]::Min($idx, $sorted.Count - 1))
    return [Math]::Round($sorted[$idx], 2)
}

function Send-Http {
    param(
        [string]$Method,
        [string]$Url,
        [hashtable]$Headers = @{},
        [string]$Body = $null,
        [string]$MediaType = "application/json"
    )
    $req = New-Object System.Net.Http.HttpRequestMessage([System.Net.Http.HttpMethod]::new($Method), $Url)
    foreach ($k in $Headers.Keys) {
        $null = $req.Headers.TryAddWithoutValidation($k, $Headers[$k])
    }
    if ($Method -ne "GET" -and -not [string]::IsNullOrEmpty($Body)) {
        $req.Content = New-Object System.Net.Http.StringContent($Body, [System.Text.Encoding]::UTF8, $MediaType)
    }
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $resp = $Http.SendAsync($req).GetAwaiter().GetResult()
    $content = $resp.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    $sw.Stop()
    return [PSCustomObject]@{
        Status  = [int]$resp.StatusCode
        Content = $content
        Ms      = $sw.Elapsed.TotalMilliseconds
    }
}

function Psql-Scalar {
    param([string]$Query)
    $raw = docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c $Query
    if ($null -eq $raw) { return "" }
    return (($raw -join "`n").Trim())
}

Write-Host "==================================================================" -ForegroundColor Cyan
Write-Host " INICIO DAS MEDICOES FORMAIS RNF01 a RNF08 (T34)" -ForegroundColor Cyan
Write-Host "==================================================================" -ForegroundColor Cyan

# Autenticar utilizadores no Painel (P4/P5)
$tokAdmin = ((Send-Http -Method POST -Url "http://localhost:8087/api/acessos/login" -Body '{"email":"admin@map.pt","password":"admin123"}').Content | ConvertFrom-Json).token
$tokPent  = ((Send-Http -Method POST -Url "http://localhost:8087/api/acessos/login" -Body '{"email":"pentagono@map.pt","password":"pentagono123"}').Content | ConvertFrom-Json).token

# -----------------------------------------------------------------------------
# RNF01: 1000 submissoes INT-01 (p95 <= 1000 ms) + 100 consultas Painel (p95 <= 2000 ms)
# -----------------------------------------------------------------------------
Write-Host "`n[RNF01] A enviar 1000 submissoes para INT-01 (n1-ingestao)..." -ForegroundColor Yellow
$temposIngest = New-Object System.Collections.Generic.List[double]
$okIngest = 0
for ($i = 1; $i -le 1000; $i++) {
    $csvLine = "AT-BRAGA,L01,V-RNF01-$i,P01,08:00:00,08:15:00,41.5454,-8.4265"
    $r = Send-Http -Method POST -Url "http://localhost:8081/api/ingest" `
        -Headers @{ "X-Fonte-Id" = "AT-BRAGA"; "X-Formato" = "CSV" } `
        -Body $csvLine -MediaType "text/csv"
    $temposIngest.Add($r.Ms)
    if ($r.Status -eq 202) { $okIngest++ }
}
$p95Ingest = Get-Percentile -Values $temposIngest.ToArray() -Percentile 95
$avgIngest = [Math]::Round(($temposIngest | Measure-Object -Average).Average, 2)
$maxIngest = [Math]::Round(($temposIngest | Measure-Object -Maximum).Maximum, 2)

Write-Host "[RNF01] A executar 100 consultas ao Painel (INT-05)..." -ForegroundColor Yellow
$temposPainel = New-Object System.Collections.Generic.List[double]
$okPainel = 0
for ($i = 1; $i -le 100; $i++) {
    $r = Send-Http -Method GET -Url "http://localhost:8087/api/painel/resumo" -Headers @{ "X-Auth-Token" = $tokPent }
    $temposPainel.Add($r.Ms)
    if ($r.Status -eq 200) { $okPainel++ }
}
$p95Painel = Get-Percentile -Values $temposPainel.ToArray() -Percentile 95
$avgPainel = [Math]::Round(($temposPainel | Measure-Object -Average).Average, 2)

$Resultados["RNF01"] = [ordered]@{
    submissoesTotal = 1000
    submissoes202   = $okIngest
    ingestAvgMs     = $avgIngest
    ingestP95Ms     = $p95Ingest
    ingestMaxMs     = $maxIngest
    consultasTotal  = 100
    consultas200    = $okPainel
    painelAvgMs     = $avgPainel
    painelP95Ms     = $p95Painel
    passou          = ($okIngest -eq 1000 -and $p95Ingest -le 1000 -and $okPainel -eq 100 -and $p95Painel -le 2000)
}
Write-Host "  -> INT-01: $okIngest/1000 HTTP 202 | avg=${avgIngest}ms | p95=${p95Ingest}ms (alvo <=1000ms) | max=${maxIngest}ms" -ForegroundColor Green
Write-Host "  -> INT-05: $okPainel/100 HTTP 200 | avg=${avgPainel}ms | p95=${p95Painel}ms (alvo <=2000ms)" -ForegroundColor Green

# Aguardar drenagem do lote RNF01
Start-Sleep -Seconds 3

# -----------------------------------------------------------------------------
# RNF03: Lote misto de 380 registos (372 validos + 8 invalidos)
# -----------------------------------------------------------------------------
Write-Host "`n[RNF03] A submeter lote misto de 380 registos (372 validos + 8 invalidos)..." -ForegroundColor Yellow
$sb = New-Object System.Text.StringBuilder
[void]$sb.AppendLine("autoridadeId,linhaId,viagemId,paragemId,horaPartida,horaChegada,latitude,longitude")
for ($i = 1; $i -le 372; $i++) {
    [void]$sb.AppendLine("AT-BRAGA,L01,V-RNF03-$i,P01,08:00:00,08:20:00,41.5454,-8.4265")
}
# 8 invalidos propositados (3 sem linhaId, 3 horaChegada < horaPartida, 2 lat fora de limites)
for ($i = 1; $i -le 3; $i++) { [void]$sb.AppendLine("AT-BRAGA,,V-RNF03-INV-L$i,P01,08:00:00,08:20:00,41.5454,-8.4265") }
for ($i = 1; $i -le 3; $i++) { [void]$sb.AppendLine("AT-BRAGA,L03,V-RNF03-INV-H$i,P02,11:30:00,11:05:00,41.5454,-8.4265") }
for ($i = 1; $i -le 2; $i++) { [void]$sb.AppendLine("AT-BRAGA,L03,V-RNF03-INV-C$i,P03,12:00:00,12:20:00,99.9999,-8.4265") }

$loteRnf03 = "LOTE-RNF03-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$swRnf03 = [System.Diagnostics.Stopwatch]::StartNew()
$r03 = Send-Http -Method POST -Url "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-BRAGA"; "X-Formato" = "CSV"; "X-Lote-Id" = $loteRnf03 } `
    -Body $sb.ToString() -MediaType "text/csv"

$val03 = 0; $rej03 = 0
for ($w = 0; $w -lt 40; $w++) {
    $val03 = [int](Psql-Scalar "SELECT COUNT(*) FROM registos_validos WHERE id_lote = '$loteRnf03';")
    $rej03 = [int](Psql-Scalar "SELECT COUNT(*) FROM registos_rejeitados WHERE id_lote = '$loteRnf03';")
    if ($val03 -eq 372 -and $rej03 -eq 8) { break }
    Start-Sleep -Milliseconds 250
}
$swRnf03.Stop()
$rnf03Ms = [Math]::Round($swRnf03.Elapsed.TotalMilliseconds, 1)
$Resultados["RNF03"] = [ordered]@{
    loteId     = $loteRnf03
    httpStatus = $r03.Status
    validos    = $val03
    rejeitados = $rej03
    tempoTotalMs = $rnf03Ms
    passou     = ($r03.Status -eq 202 -and $val03 -eq 372 -and $rej03 -eq 8 -and $rnf03Ms -le 5000)
}
Write-Host "  -> Lote 380: validos=$val03/372, rejeitados=$rej03/8, tempo total=${rnf03Ms}ms (alvo <=5000ms)" -ForegroundColor Green

# -----------------------------------------------------------------------------
# RNF02: Medicao de latencia interna N2 (<= 500 ms) e ponta a ponta (<= 5000 ms)
# -----------------------------------------------------------------------------
Write-Host "`n[RNF02] A calcular latencias reais (interna N2 e ponta a ponta) sobre o lote RNF03..." -ForegroundColor Yellow
$stats02 = Psql-Scalar @"
SELECT
  ROUND((PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (timestamp_validacao - timestamp_normalizacao)) * 1000))::numeric, 2) || '|' ||
  ROUND(AVG(EXTRACT(EPOCH FROM (timestamp_validacao - timestamp_normalizacao)) * 1000)::numeric, 2) || '|' ||
  ROUND((PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (timestamp_validacao - timestamp_evento)) * 1000))::numeric, 2) || '|' ||
  ROUND(AVG(EXTRACT(EPOCH FROM (timestamp_validacao - timestamp_evento)) * 1000)::numeric, 2)
FROM registos_validos
WHERE id_lote = '$loteRnf03';
"@
$p02 = $stats02.Split("|")
$Resultados["RNF02"] = [ordered]@{
    internoN2P95Ms = [double]$p02[0]
    internoN2AvgMs = [double]$p02[1]
    e2eP95Ms       = [double]$p02[2]
    e2eAvgMs       = [double]$p02[3]
    passou         = ([double]$p02[0] -le 500.0 -and [double]$p02[2] -le 5000.0)
}
Write-Host "  -> Interno N2: avg=$($p02[1])ms | p95=$($p02[0])ms (alvo <=500ms)" -ForegroundColor Green
Write-Host "  -> E2E rececao->validacao: avg=$($p02[3])ms | p95=$($p02[2])ms (alvo <=5000ms)" -ForegroundColor Green

# -----------------------------------------------------------------------------
# RNF04: Indisponibilidade NAP (503) + Retencao CH4 + Recuperacao + Idempotencia
# -----------------------------------------------------------------------------
Write-Host "`n[RNF04] A desligar NAP (503), submeter lote e medir recuperacao sem duplicados..." -ForegroundColor Yellow
$null = Send-Http -Method POST -Url "http://localhost:8089/api/nap/estado?ativo=false"

$loteRnf04 = "LOTE-RNF04-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$jsonRnf04 = "{`"autoridade`":`"AT-B`",`"loteId`":`"$loteRnf04`",`"registos`":[{`"codigoLinha`":`"B99`",`"codigoViagem`":`"V-RNF04-1`",`"codigoParagem`":`"PB-99`",`"partida`":`"10:00:00`",`"chegada`":`"10:20:00`",`"lat`":41.445,`"lon`":-8.295}]}"
$null = Send-Http -Method POST -Url "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-B"; "X-Formato" = "JSON" } `
    -Body $jsonRnf04 -MediaType "application/json"

# Aguardar janela de agregacao (5s) + retencao em FALHA_RETRY durante indisponibilidade (15s)
Start-Sleep -Seconds 15
$conjuntoRetry = Psql-Scalar "SELECT conjunto_id FROM conjuntos_exportacao WHERE estado_envio = 'FALHA_RETRY' ORDER BY data_hora_criacao DESC LIMIT 1;"
$tentativasDuranteFalha = Psql-Scalar "SELECT COALESCE(tentativas, 0) FROM conjuntos_exportacao WHERE conjunto_id = '$conjuntoRetry';"

$swRec = [System.Diagnostics.Stopwatch]::StartNew()
$null = Send-Http -Method POST -Url "http://localhost:8089/api/nap/estado?ativo=true"

$estadoFinal = ""
for ($w = 0; $w -lt 40; $w++) {
    $estadoFinal = Psql-Scalar "SELECT estado_envio FROM conjuntos_exportacao WHERE conjunto_id = '$conjuntoRetry';"
    if ($estadoFinal -eq "CONFIRMADO") { break }
    Start-Sleep -Milliseconds 500
}
$swRec.Stop()
$recSec = [Math]::Round($swRec.Elapsed.TotalSeconds, 2)

# Forcar reenvio duplicado com mesmo conjuntoId ao nap-simulado para comprovar idempotencia
$rDupNap = Send-Http -Method POST -Url "http://localhost:8089/api/nap/conjuntos" `
    -Body "{`"conjuntoId`":`"$conjuntoRetry`",`"formato`":`"NETEX`",`"totalRegistos`":1}"
$dupBody = $rDupNap.Content | ConvertFrom-Json

$Resultados["RNF04"] = [ordered]@{
    conjuntoId              = $conjuntoRetry
    janelaFalhaSimuladaSeg  = 15
    tentativasDuranteFalha  = [int]$tentativasDuranteFalha
    estadoAposRecuperacao   = $estadoFinal
    tempoRecuperacaoSeg     = $recSec
    testeDuplicadoEstado    = $dupBody.estado
    duplicadosDetetadosNap  = $dupBody.duplicadosDetetados
    passou                  = ($estadoFinal -eq "CONFIRMADO" -and $recSec -le 300 -and $dupBody.estado -eq "DUPLICADO_IGNORADO")
}
Write-Host "  -> Conjunto $conjuntoRetry retido (tentativas=$tentativasDuranteFalha) -> $estadoFinal em ${recSec}s (alvo <=300s) | Duplicado=$($dupBody.estado)" -ForegroundColor Green

# -----------------------------------------------------------------------------
# RNF06 & RNF05: Escalamento horizontal (--scale n2-validacao=2) a 50 ev/s + paragem de 1 replica
# -----------------------------------------------------------------------------
Write-Host "`n[RNF06] A escalar n2-validacao para 2 replicas e injetar pico 5x (50 ev/s durante 12s)..." -ForegroundColor Yellow
docker compose -f $ComposeFile --profile app up -d --no-deps --scale n2-validacao=2 n2-validacao | Out-Null
Start-Sleep -Seconds 14

$rStart5x = Send-Http -Method POST -Url "http://localhost:8082/api/simulador/start?numVeiculos=20&numRotas=5&eventosPorSegundo=50&cenario=normal"
$execId5x = ($rStart5x.Content | ConvertFrom-Json).estado.idExecucao
Start-Sleep -Seconds 12
$rStop5x = Send-Http -Method POST -Url "http://localhost:8082/api/simulador/stop"
$emitidos5x = ($rStop5x.Content | ConvertFrom-Json).estado.eventosNaExecucao
Start-Sleep -Seconds 4

$validados5x = [int](Psql-Scalar "SELECT COUNT(*) FROM registos_validos WHERE id_lote = '$execId5x';")
$stats06 = Psql-Scalar @"
SELECT
  ROUND((PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (timestamp_validacao - timestamp_normalizacao)) * 1000))::numeric, 2) || '|' ||
  ROUND((PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (timestamp_validacao - timestamp_evento)) * 1000))::numeric, 2)
FROM registos_validos
WHERE id_lote = '$execId5x';
"@
$p06 = $stats06.Split("|")
$Resultados["RNF06"] = [ordered]@{
    replicasN2     = 2
    taxaAlvoEvSeg  = 50
    eventosEmitidos = $emitidos5x
    eventosValidados = $validados5x
    internoN2P95Ms = [double]$p06[0]
    e2eP95Ms       = [double]$p06[1]
    passou         = ($validados5x -eq $emitidos5x -and [double]$p06[0] -le 500.0 -and [double]$p06[1] -le 5000.0)
}
Write-Host "  -> Pico 5x (50 ev/s, 2 replicas N2): emitidos=$emitidos5x, validados=$validados5x, interno p95=$($p06[0])ms, E2E p95=$($p06[1])ms" -ForegroundColor Green

Write-Host "`n[RNF05] A parar 1 replica de n2-validacao durante carga continua (10 ev/s)..." -ForegroundColor Yellow
$rStart05 = Send-Http -Method POST -Url "http://localhost:8082/api/simulador/start?numVeiculos=20&numRotas=5&eventosPorSegundo=10&cenario=normal"
$execId05 = ($rStart05.Content | ConvertFrom-Json).estado.idExecucao
Start-Sleep -Seconds 3
docker stop acsi-map-m3-n2-validacao-2 | Out-Null
Start-Sleep -Seconds 5
$rStop05 = Send-Http -Method POST -Url "http://localhost:8082/api/simulador/stop"
$emitidos05 = ($rStop05.Content | ConvertFrom-Json).estado.eventosNaExecucao
$swRebal = [System.Diagnostics.Stopwatch]::StartNew()
$validados05 = 0
for ($w = 0; $w -lt 60; $w++) {
    $validados05 = [int](Psql-Scalar "SELECT COUNT(*) FROM registos_validos WHERE id_lote = '$execId05';")
    if ($validados05 -eq $emitidos05) { break }
    Start-Sleep -Milliseconds 500
}
$swRebal.Stop()
$rebalSec = [Math]::Round($swRebal.Elapsed.TotalSeconds, 2)
docker rm -f acsi-map-m3-n2-validacao-2 | Out-Null

$Resultados["RNF05"] = [ordered]@{
    execucaoId       = $execId05
    eventosEmitidos  = $emitidos05
    eventosValidados = $validados05
    perdas           = ($emitidos05 - $validados05)
    tempoDrenagemRebalanceSeg = $rebalSec
    passou           = ($emitidos05 -gt 0 -and $validados05 -eq $emitidos05)
}
Write-Host "  -> Continuidade apos paragem de n2-validacao-2: emitidos=$emitidos05, validados=$validados05, perdas=$($emitidos05 - $validados05), drenagem=${rebalSec}s" -ForegroundColor Green

# -----------------------------------------------------------------------------
# RNF07: Orientacao a mensagens — parar consumidor (n3-distribuicao) sem bloquear produtor
# -----------------------------------------------------------------------------
Write-Host "`n[RNF07] A parar consumidor n3-distribuicao, submeter lote e validar desacoplamento..." -ForegroundColor Yellow
docker stop acsi-map-m3-n3-distribuicao-1 | Out-Null
$loteRnf07 = "LOTE-RNF07-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$r07 = Send-Http -Method POST -Url "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-BRAGA"; "X-Formato" = "CSV"; "X-Lote-Id" = $loteRnf07 } `
    -Body "AT-BRAGA,L07,V-RNF07-$loteRnf07,P07,13:00:00,13:15:00,41.5454,-8.4265" -MediaType "text/csv"

$val07EnquantoParado = 0
$idReg07 = ""
for ($w = 0; $w -lt 30; $w++) {
    $val07EnquantoParado = [int](Psql-Scalar "SELECT COUNT(*) FROM registos_validos WHERE id_lote = '$loteRnf07';")
    if ($val07EnquantoParado -ge 1) {
        $idReg07 = Psql-Scalar "SELECT id_registo FROM registos_validos WHERE id_lote = '$loteRnf07' LIMIT 1;"
        break
    }
    Start-Sleep -Milliseconds 500
}

docker start acsi-map-m3-n3-distribuicao-1 | Out-Null
$exportado07 = 0
for ($w = 0; $w -lt 65; $w++) {
    $exportado07 = [int](Psql-Scalar "SELECT COUNT(*) FROM conjuntos_exportacao WHERE estado_envio = 'CONFIRMADO' AND ids_registos::text LIKE '%$idReg07%';")
    if ($exportado07 -ge 1) { break }
    Start-Sleep -Seconds 1
}
$Resultados["RNF07"] = [ordered]@{
    httpStatusProdutorComConsumidorParado = $r07.Status
    validadoEnquantoN3Parado              = $val07EnquantoParado
    exportadoAposRetomaN3                 = $exportado07
    passou                                = ($r07.Status -eq 202 -and $val07EnquantoParado -eq 1 -and $exportado07 -ge 1)
}
Write-Host "  -> Produtor com N3 parado: HTTP $($r07.Status), validado=$val07EnquantoParado, exportado apos retoma=$exportado07" -ForegroundColor Green

# -----------------------------------------------------------------------------
# RNF08: Suportabilidade — registar nova fonte (AT-FAMALICAO) sem alterar codigo nem reiniciar
# -----------------------------------------------------------------------------
Write-Host "`n[RNF08] A registar nova fonte AT-FAMALICAO via P5 REST e ingerir sem reiniciar..." -ForegroundColor Yellow
$rFonte08 = Send-Http -Method POST -Url "http://localhost:8087/api/admin/fontes" `
    -Headers @{ "X-Auth-Token" = $tokAdmin } `
    -Body '{"idFonte":"AT-FAMALICAO","autoridadeId":"AT-FAMALICAO","nomeFonte":"MobiAve Famalicao CSV","territorio":"Municipio de Vila Nova de Famalicao","formatoOrigem":"CSV","tipoFluxo":"ESTATICO"}'
Start-Sleep -Seconds 2
$loteRnf08 = "LOTE-RNF08-" + [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$rIng08 = Send-Http -Method POST -Url "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-FAMALICAO"; "X-Formato" = "CSV"; "X-Lote-Id" = $loteRnf08 } `
    -Body "AT-FAMALICAO,F01,VF-01,PF-01,09:00:00,09:25:00,41.4080,-8.5198" -MediaType "text/csv"
Start-Sleep -Seconds 3
$val08 = [int](Psql-Scalar "SELECT COUNT(*) FROM registos_validos WHERE autoridade_id = 'AT-FAMALICAO' AND id_lote = '$loteRnf08';")
$aud08 = [int](Psql-Scalar "SELECT COUNT(*) FROM auditoria_config WHERE entidade_id = 'AT-FAMALICAO';")

$Resultados["RNF08"] = [ordered]@{
    httpRegistoFonte = $rFonte08.Status
    httpIngestao     = $rIng08.Status
    validadoEmBd     = $val08
    auditoriaRegistada = $aud08
    passou           = (($rFonte08.Status -eq 201 -or $rFonte08.Status -eq 200) -and $rIng08.Status -eq 202 -and $val08 -eq 1 -and $aud08 -ge 1)
}
Write-Host "  -> Nova fonte AT-FAMALICAO: registo HTTP $($rFonte08.Status), ingestao HTTP $($rIng08.Status), validado=$val08, auditoria=$aud08" -ForegroundColor Green

$jsonOut = $Resultados | ConvertTo-Json -Depth 5
$outPath = Join-Path $PSScriptRoot "resultados_rnf_latest.json"
[System.IO.File]::WriteAllText($outPath, $jsonOut, (New-Object System.Text.UTF8Encoding($false)))

Write-Host "`n==================================================================" -ForegroundColor Cyan
Write-Host " RESULTADOS GRAVADOS EM: $outPath" -ForegroundColor Cyan
Write-Host "==================================================================" -ForegroundColor Cyan
Write-Output $jsonOut

$falhas = @($Resultados.Keys | Where-Object { -not $Resultados[$_].passou }).Count
if ($falhas -gt 0) {
    Write-Host "ATENCAO: $falhas RNF(s) nao cumpriram o criterio!" -ForegroundColor Red
    exit 1
}
Write-Host "TODOS OS 8 RNF (RNF01 a RNF08) CUMPRIDOS COM SUCESSO!" -ForegroundColor Green

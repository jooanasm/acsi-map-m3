# =============================================================================
# Demonstracao ao Vivo da Componente de Transformacao / Uniformizacao ({O.2.0.1.c})
# Mostra no terminal + prepara links diretos para o Painel (INT-05):
#   1. Entrada heterogenea (CSV, JSON com chaves proprias e Evento Simulador RT)
#   2. Conversao pelo Motor de Normalizacao {O.2.0.1.c} (RegistryConversores -> RegistoCanonico)
#   3. Encaminhamento Dead-Letter de falhas de normalizacao (NORM-001 e NORM-002 -> {O.2.1.1.c})
#   4. Logs e metricas reais por filtro no contentor n2-validacao
# =============================================================================

$ErrorActionPreference = "Stop"
$Pass = 0
$Fail = 0

function Check {
    param([bool]$Ok, [string]$Msg)
    if ($Ok) { Write-Host "[PASS] $Msg" -ForegroundColor Green; $script:Pass++ }
    else     { Write-Host "[FAIL] $Msg" -ForegroundColor Red;   $script:Fail++ }
}

function Invoke-Api {
    param([string]$Method, [string]$Uri, [hashtable]$Headers = @{}, [string]$Body = "", [string]$ContentType = "text/plain; charset=utf-8")
    try {
        $p = @{ Method = $Method; Uri = $Uri; Headers = $Headers; UseBasicParsing = $true }
        if ($Method -ne "GET" -and -not [string]::IsNullOrEmpty($Body)) {
            $p["Body"] = [System.Text.Encoding]::UTF8.GetBytes($Body)
            $p["ContentType"] = $ContentType
        }
        $r = Invoke-WebRequest @p
        return [PSCustomObject]@{ Status = [int]$r.StatusCode; Content = $r.Content }
    } catch {
        $resp = $_.Exception.Response
        if ($null -ne $resp) {
            $sr = New-Object System.IO.StreamReader($resp.GetResponseStream())
            return [PSCustomObject]@{ Status = [int]$resp.StatusCode; Content = $sr.ReadToEnd() }
        }
        throw
    }
}

$tsTag = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$loteCsvId  = "DEMO-NORM-CSV-$tsTag"
$loteJsonId = "DEMO-NORM-JSON-$tsTag"
$loteNorm01 = "DEMO-NORM001-$tsTag"

Write-Host "`n==================================================================" -ForegroundColor Cyan
Write-Host " DEMONSTRACAO: UNIFORMIZACAO PARA ESQUEMA CANONICO ({O.2.0.1.c})" -ForegroundColor Cyan
Write-Host "==================================================================" -ForegroundColor Cyan

# 1. Submeter Lote CSV Misto (1 valido + 1 linha CSV corrompida -> NORM-002)
Write-Host "`n=== 1. Submeter CSV (AT-BRAGA): 1 registo valido + 1 linha incompleta (NORM-002) ===" -ForegroundColor Yellow
$csvDemo = @"
autoridadeId,linhaId,viagemId,paragemId,horaPartida,horaChegada,latitude,longitude
AT-BRAGA,L-DEMO-CSV,V-CSV-$tsTag,P-BRG-01,08:10:00,08:25:00,41.5512,-8.4228
AT-BRAGA,L-CORROMPIDA,V-ERR-NORM-$tsTag,COLUNAS_EM_FALTA
"@
$rCsv = Invoke-Api -Method POST -Uri "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-BRAGA"; "X-Formato" = "CSV"; "X-Lote-Id" = $loteCsvId } `
    -Body $csvDemo -ContentType "text/csv; charset=utf-8"
Check ($rCsv.Status -eq 202) "Lote CSV submetido em INT-01 -> HTTP $($rCsv.Status) $($rCsv.Content)"

# 2. Submeter Lote JSON Misto com nomes heterogeneos (codigoLinha/partida/lat + 1 lat corrompida -> NORM-002)
Write-Host "`n=== 2. Submeter JSON (AT-GUIMARAES): chaves heterogeneas + 1 tipo invalido (NORM-002) ===" -ForegroundColor Yellow
$jsonDemo = @"
{
  "autoridade": "AT-GUIMARAES",
  "loteId": "$loteJsonId",
  "registos": [
    {
      "codigoLinha": "G-DEMO-JSON",
      "codigoViagem": "V-JSON-$tsTag",
      "codigoParagem": "P-GUI-09",
      "partida": "09:05:00",
      "chegada": "09:22:00",
      "lat": 41.4425,
      "lon": -8.2918
    },
    {
      "codigoLinha": "G-CORROMPIDA",
      "codigoViagem": "V-JSON-ERR-$tsTag",
      "codigoParagem": "P-GUI-99",
      "partida": "09:30:00",
      "chegada": "09:45:00",
      "lat": "COORD_ILEGIVEL",
      "lon": -8.2918
    }
  ]
}
"@
$rJson = Invoke-Api -Method POST -Uri "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-GUIMARAES"; "X-Formato" = "JSON"; "X-Lote-Id" = $loteJsonId } `
    -Body $jsonDemo -ContentType "application/json; charset=utf-8"
Check ($rJson.Status -eq 202) "Lote JSON submetido em INT-01 -> HTTP $($rJson.Status) $($rJson.Content)"

# 3. Emitir 1 Evento Tempo Real do Simulador (INT-02 -> SIMULADOR -> RegistoCanonico TEMPO_REAL)
Write-Host "`n=== 3. Emitir Evento Tempo Real no Simulador (INT-02 -> ConversorSimulador) ===" -ForegroundColor Yellow
$rSim = Invoke-Api -Method POST -Uri "http://localhost:8082/api/simulador/emitir?cenario=atraso"
Check ($rSim.Status -eq 202) "Evento Tempo Real emitido em INT-02 -> HTTP $($rSim.Status)"

# 4. Injetar 1 Registo com Formato Nao Suportado (XML-LEGADO) em CH1 para demonstrar NORM-001
Write-Host "`n=== 4. Injetar formato sem conversor (XML-LEGADO) em CH1 (map.ingest.raw -> NORM-001) ===" -ForegroundColor Yellow
$msgNorm01 = "{`"idRegisto`":`"REG-NORM001-$tsTag`",`"idLote`":`"$loteNorm01`",`"idFonte`":`"AT-BRAGA`",`"autoridadeId`":`"AT-BRAGA`",`"formato`":`"XML-LEGADO`",`"tipoFluxo`":`"ESTATICO`",`"timestampRececao`":`"$([DateTime]::UtcNow.ToString('o'))`",`"payloadBruto`":`"<horario><linha>99</linha></horario>`"}"
$msgNorm01 | docker exec -i map-n4-kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:29092 --topic map.ingest.raw | Out-Null
Check ($LASTEXITCODE -eq 0) "Mensagem com formato 'XML-LEGADO' publicada em CH1 (map.ingest.raw)"

Write-Host "`nA aguardar processamento pelos filtros Apache Camel em n2-validacao (3s)..." -ForegroundColor DarkGray
Start-Sleep -Seconds 3

# 5. Mostrar ANTES -> CONVERSOR -> DEPOIS (Esquema Canonico Unico) diretamente da BD
Write-Host "`n=== 5. Evidencia ANTES (Bruto Original) -> {O.2.0.1.c} -> DEPOIS (Esquema Canonico) ===" -ForegroundColor Cyan
$rowsValidos = docker exec map-n5-postgres psql -U map_user -d map_db -t -A -F "|" -c @"
SELECT id_registo, autoridade_id, formato_origem, conversor_usado,
       COALESCE(ROUND(duracao_normalizacao_ms::numeric, 3)::text, '0'),
       COALESCE(ROUND(duracao_pipeline_ms::numeric, 3)::text, '0'),
       payload_original, payload_canonico::text
FROM registos_validos
WHERE id_lote IN ('$loteCsvId', '$loteJsonId')
   OR (tipo_fluxo = 'TEMPO_REAL' AND payload_original IS NOT NULL)
ORDER BY timestamp_validacao DESC
LIMIT 3;
"@

$foundValidos = 0
foreach ($line in $rowsValidos) {
    if ([string]::IsNullOrWhiteSpace($line)) { continue }
    $parts = $line.Split("|", 8)
    if ($parts.Length -lt 8) { continue }
    $foundValidos++
    Write-Host "`n------------------------------------------------------------------" -ForegroundColor DarkCyan
    Write-Host " [$($parts[1])] Formato Origem: $($parts[2]) -> Conversor: $($parts[3])" -ForegroundColor White
    Write-Host " Latencia Filtro 1 ({O.2.0.1.c}): $($parts[4]) ms | Pipeline N2 Total: $($parts[5]) ms" -ForegroundColor Green
    Write-Host " [ANTES - Payload Bruto Original]:" -ForegroundColor Yellow
    Write-Host "   $($parts[6])"
    Write-Host " [DEPOIS - RegistoCanonico Unico (DC4)]:" -ForegroundColor Cyan
    Write-Host "   $($parts[7])"
    Write-Host " [Inspecao Visual Modal Aba 2]: http://localhost:8087/painel/transformacao?registoId=$($parts[0])&aba=2" -ForegroundColor Magenta
}
Check ($foundValidos -ge 2) "Transformacoes CSV/JSON/Tempo-Real persistidas com payload_original, conversor_usado e latencia ms ($foundValidos exemplos exibidos)"

# 6. Mostrar Falhas de Normalizacao (NORM-001 e NORM-002) retidas pelo Gestor de Rejeicoes ({O.2.1.1.c})
Write-Host "`n=== 6. Evidencia de Falhas na Normalizacao ({O.2.0.1.c} -> CH3 -> {O.2.1.1.c}/{O.2.1.2.d}) ===" -ForegroundColor Cyan
$rowsNormErr = docker exec map-n5-postgres psql -U map_user -d map_db -t -A -F "|" -c @"
SELECT id_rejeicao, autoridade_id, COALESCE(formato_origem, '-'), codigo_regra, motivo_nao_tecnico, payload_original
FROM registos_rejeitados
WHERE id_lote IN ('$loteCsvId', '$loteJsonId', '$loteNorm01')
  AND fase_falha = 'NORMALIZACAO'
ORDER BY data_hora_rejeicao ASC;
"@

$normErrCount = 0
foreach ($line in $rowsNormErr) {
    if ([string]::IsNullOrWhiteSpace($line)) { continue }
    $p = $line.Split("|", 6)
    if ($p.Length -lt 6) { continue }
    $normErrCount++
    Write-Host "  - [$($p[3])] Autoridade=$($p[1]) | Formato=$($p[2]) | Bruto='$($p[5])'" -ForegroundColor Red
    Write-Host "    Motivo nao tecnico: $($p[4])" -ForegroundColor Gray
    Write-Host "    Modal Aba 2: http://localhost:8087/painel/transformacao?registoId=$($p[0])&aba=2" -ForegroundColor Magenta
}
Check ($normErrCount -eq 3) "As 3 falhas de normalizacao (1 NORM-001 + 2 NORM-002) foram isoladas sem bloquear os registos validos dos mesmos lotes"

# 7. Consultar Logs Estruturados e Endpoint de Metricas Internas de n2-validacao
Write-Host "`n=== 7. Logs Estruturados e Metricas por Filtro no Contentor n2-validacao ===" -ForegroundColor Cyan
$n2Container = (docker ps --filter "name=n2-validacao" --format "{{.Names}}" | Select-Object -First 1)
if (-not [string]::IsNullOrWhiteSpace($n2Container)) {
    Write-Host "Ultimos logs [N2-NORMALIZACAO] em ${n2Container}:" -ForegroundColor DarkGray
    docker logs --tail 40 $n2Container 2>&1 | Select-String "N2-NORMALIZACAO" | Select-Object -Last 6 | ForEach-Object {
        Write-Host "  $_" -ForegroundColor DarkGray
    }
}

Write-Host "`n=========================================" -ForegroundColor Cyan
Write-Host "RESUMO DEMO TRANSFORMACAO: $Pass PASS | $Fail FAIL" -ForegroundColor $(if ($Fail -eq 0) { "Green" } else { "Red" })
Write-Host "=========================================" -ForegroundColor Cyan
if ($Fail -gt 0) { exit 1 }

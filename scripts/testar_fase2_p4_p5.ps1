# =============================================================================
# Script de Validacao Fase 2 (P4 Painel + P5 Admin Dinamico RNF08)
# Executa contra a stack Docker com dados ja ingeridos da Fase 1.
# =============================================================================

$ErrorActionPreference = "Stop"
$Pass = 0
$Fail = 0

function Check {
    param([bool]$Ok, [string]$Msg)
    if ($Ok) { Write-Host "[PASS] $Msg" -ForegroundColor Green; $script:Pass++ }
    else     { Write-Host "[FAIL] $Msg" -ForegroundColor Red;   $script:Fail++ }
}

function Call-Api {
    param([string]$Method, [string]$Uri, [hashtable]$Headers = @{}, [string]$Body = "", [string]$ContentType = "application/json; charset=utf-8")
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

Write-Host "`n=== 1. Validar Thymeleaf /login (INT-05) ===" -ForegroundColor Cyan
$rLoginHtml = Call-Api -Method GET -Uri "http://localhost:8087/login"
Check ($rLoginHtml.Status -eq 200 -and $rLoginHtml.Content -match "Minho Access Point") "Pagina Thymeleaf /login responde HTTP 200"

Write-Host "`n=== 2. Validar P4 - Isolamento Territorial (RES-O02) e Metricas Reais ===" -ForegroundColor Cyan
$tokBraga = ((Call-Api -Method POST -Uri "http://localhost:8087/api/acessos/login" -Body '{"email":"braga@map.pt","password":"braga123"}').Content | ConvertFrom-Json).token
$tokPent  = ((Call-Api -Method POST -Uri "http://localhost:8087/api/acessos/login" -Body '{"email":"pentagono@map.pt","password":"pentagono123"}').Content | ConvertFrom-Json).token
$tokAdmin = ((Call-Api -Method POST -Uri "http://localhost:8087/api/acessos/login" -Body '{"email":"admin@map.pt","password":"admin123"}').Content | ConvertFrom-Json).token

# Tecnico de Braga tenta consultar AT-B -> deve ser forcado a AT-BRAGA
$resBraga = (Call-Api -Method GET -Uri "http://localhost:8087/api/painel/resumo?autoridade=AT-B" -Headers @{ "X-Auth-Token" = $tokBraga }).Content | ConvertFrom-Json
Check ($resBraga.ambitoAutoridade -eq "AT-BRAGA" -and $resBraga.totalAceites -eq 3 -and $resBraga.totalRejeitados -eq 3 -and $resBraga.totalExportadosNAP -eq 3) `
    "Isolamento RES-O02 (AT-BRAGA): ambito=$($resBraga.ambitoAutoridade), aceites=$($resBraga.totalAceites), rejeitados=$($resBraga.totalRejeitados), taxa=$($resBraga.taxaValidade)%, exportadosNAP=$($resBraga.totalExportadosNAP)"

$rejBraga = (Call-Api -Method GET -Uri "http://localhost:8087/api/painel/rejeicoes" -Headers @{ "X-Auth-Token" = $tokBraga }).Content | ConvertFrom-Json
$soBraga = ($rejBraga | Where-Object { $_.autoridadeId -ne "AT-BRAGA" }).Count -eq 0
Check ($rejBraga.Count -eq 3 -and $soBraga) "Tecnico AT-BRAGA ve estritamente as suas 3 rejeicoes (sem fuga de AT-B ou DESCONHECIDA)"

# Pentagono Urbano -> visao GLOBAL
$resGlobal = (Call-Api -Method GET -Uri "http://localhost:8087/api/painel/resumo" -Headers @{ "X-Auth-Token" = $tokPent }).Content | ConvertFrom-Json
Check ($resGlobal.ambitoAutoridade -eq "GLOBAL" -and $resGlobal.totalAceites -ge 30 -and $resGlobal.totalRejeitados -ge 7) `
    "Visao GLOBAL Pentagono Urbano: aceites=$($resGlobal.totalAceites), rejeitados=$($resGlobal.totalRejeitados), taxa=$($resGlobal.taxaValidade)%, exportadosNAP=$($resGlobal.totalExportadosNAP)"

# RBAC P5: Tecnico de Braga nao pode aceder a /api/admin/fontes
$rForb = Call-Api -Method GET -Uri "http://localhost:8087/api/admin/fontes" -Headers @{ "X-Auth-Token" = $tokBraga }
Check ($rForb.Status -eq 403) "RBAC P5: TECNICO_AT bloqueado em /api/admin/fontes com HTTP $($rForb.Status)"

Write-Host "`n=== 3. Validar P5 - Configuracao Dinamica RNF08 + Auditoria + map.config.updated ===" -ForegroundColor Cyan
$rNovaFonte = Call-Api -Method POST -Uri "http://localhost:8087/api/admin/fontes" `
    -Headers @{ "X-Auth-Token" = $tokAdmin } `
    -Body '{"idFonte":"AT-GUIMARAES","autoridadeId":"AT-GUIMARAES","nomeFonte":"Guimabus CSV","territorio":"Municipio de Guimaraes","formatoOrigem":"CSV","tipoFluxo":"ESTATICO"}'
Check ($rNovaFonte.Status -eq 201 -or $rNovaFonte.Status -eq 200) "Admin registou nova fonte AT-GUIMARAES sem alterar codigo -> HTTP $($rNovaFonte.Status)"

Start-Sleep -Seconds 2

# Testar ingestao imediata da nova fonte em n1-ingestao (RNF08 / CS4)
$csvGuimaraes = "autoridadeId,linhaId,viagemId,paragemId,horaPartida,horaChegada,latitude,longitude`nAT-GUIMARAES,G01,VG-01,PG-01,09:00:00,09:20:00,41.4425,-8.2918"
$rIngGuim = Call-Api -Method POST -Uri "http://localhost:8081/api/ingest" `
    -Headers @{ "X-Fonte-Id" = "AT-GUIMARAES"; "X-Formato" = "CSV"; "X-Lote-Id" = "LOTE-RNF08-GUIM-01" } `
    -Body $csvGuimaraes -ContentType "text/csv; charset=utf-8"
Check ($rIngGuim.Status -eq 202 -or $rIngGuim.Status -eq 200) "RNF08 ao vivo: n1-ingestao aceitou AT-GUIMARAES imediatamente sem reiniciar -> HTTP $($rIngGuim.Status)"

Start-Sleep -Seconds 3

$auditoria = (Call-Api -Method GET -Uri "http://localhost:8087/api/admin/auditoria" -Headers @{ "X-Auth-Token" = $tokAdmin }).Content | ConvertFrom-Json
Check ($auditoria.Count -ge 1 -and $auditoria[0].entidade_id -eq "AT-GUIMARAES") "Auditoria P5 registada em auditoria_config ({O.5.0.3.d}) -> $($auditoria[0].entidade_tipo)/$($auditoria[0].entidade_id)"

$cfgOffsets = docker exec map-n4-kafka /opt/kafka/bin/kafka-get-offsets.sh --bootstrap-server localhost:29092 --topic map.config.updated
$cfgSum = 0; foreach ($l in $cfgOffsets) { $p = $l.Split(":"); if ($p.Length -eq 3) { $cfgSum += [int]$p[2] } }
Check ($cfgSum -ge 1) "Evento propagado no topico Kafka 'map.config.updated' -> total=$cfgSum"

$guimValido = (docker exec map-n5-postgres psql -U map_user -d map_db -t -A -c "SELECT COUNT(*) FROM registos_validos WHERE autoridade_id = 'AT-GUIMARAES';").Trim()
Check ([int]$guimValido -ge 1) "Registo da nova fonte AT-GUIMARAES atravessou P1 -> P2 e foi validado em registos_validos -> total=$guimValido"

# Repor AT-GUIMARAES para o formato JSON oficial das amostras reais do MAP
$null = Call-Api -Method POST -Uri "http://localhost:8087/api/admin/fontes" `
    -Headers @{ "X-Auth-Token" = $tokAdmin } `
    -Body '{"idFonte":"AT-GUIMARAES","autoridadeId":"AT-GUIMARAES","nomeFonte":"Feed Estatico JSON - Guimaraes (Guimabus)","territorio":"Municipio de Guimaraes","formatoOrigem":"JSON","tipoFluxo":"ESTATICO"}'

Write-Host "`n=========================================" -ForegroundColor Cyan
Write-Host "RESUMO FASE 2: $Pass PASS | $Fail FAIL" -ForegroundColor $(if ($Fail -eq 0) { "Green" } else { "Red" })
Write-Host "=========================================" -ForegroundColor Cyan
if ($Fail -gt 0) { exit 1 }

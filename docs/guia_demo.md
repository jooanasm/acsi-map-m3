# Guia de Demonstração ao Vivo — MAP M3 (T36)

Este guia estrutura uma demonstração fluida de **4 a 5 minutos** para a apresentação do Momento 3, com foco especial no processo de **transformação e uniformização de dados heterogéneos para o Esquema Canónico Único (`{O.2.0.1.c}`)** solicitado na aula, seguido da validação, tolerância a falhas do NAP e isolamento territorial no Painel.

---

## Pré-requisitos antes da apresentação (1 minuto antes)

1. Confirmar que o Docker Desktop está aberto e a pilha ativa:
   ```powershell
   docker compose --profile app up -d --build
   ```
2. Abrir 3 separadores no browser:
   - **Separador 1 — Painel de Qualidade & Transformação (`INT-05`):** `http://localhost:8087/painel/transformacao` (login: `admin@map.pt` / `admin123`)
   - **Separador 2 — Kafka UI (`N4`):** `http://localhost:8090`
   - **Separador 3 — Portal NAP Simulado (`INT-03`):** `http://localhost:8089/` *(API JSON em `/api/nap/conjuntos`)*

---

## Roteiro Passo a Passo (4–5 minutos)

### Passo 1 — Uniformização de formatos heterogéneos (`{O.2.0.1.c}`, ~2 min)
1. **No terminal PowerShell**, correr o script dedicado de transformação:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\demo_transformacao.ps1
   ```
2. **O que destacar no terminal para o professor:**
   - Entram **3 formatos nativos diferentes** no tópico `CH1 (map.ingest.raw)`:
     - **CSV posicional** de Braga (`AT-BRAGA,L-DEMO-CSV,...`);
     - **JSON com vocabulário próprio** de Guimarães (`codigoLinha`, `codigoViagem`, `partida`, `lat`/`lon`);
     - **Evento JSON de Tempo Real** do Simulador (`idVeiculo`, `velocidadeKmh`, `atrasoSegundos`).
   - O **`{O.2.0.1.c}` Motor de Normalização** consulta o **`RegistryConversores`** (`DC5` / `RNF08`), seleciona `ConversorCsv`, `ConversorJson` ou `ConversorSimulador` e produz exatamente o **mesmo `RegistoCanonico` único (`DC4`)**, registando o `payload_original`, o conversor usado e a latência sub-milissegundo.
   - Os **mesmos lotes** contêm registos estruturalmente corrompidos (`NORM-002`) e um formato sem conversor (`XML-LEGADO` → `NORM-001`): o *Dead-Letter Channel* (`onException` → `CH3 map.rejected` → `{O.2.1.1.c}`) isola apenas os registos inválidos **sem bloquear os registos válidos do mesmo lote** (`RNF03`).
3. **Clicar num dos links impressos pelo script** (ou ir ao Separador 1 `http://localhost:8087/painel/transformacao`):
   - Mostrar o **Stepper P1 → P2 (`{O.2.0.1.c}`) → P2 (`{O.2.0.2/3.c}`) → P3 (`{O.3.0.1.c}`)** com a latência média real em ms.
   - Clicar em **Inspecionar** num registo `JSON` aceite:
     - **Aba 1 (Entrada P1):** abrir *"Ver payload bruto original"* — mostrar que é o JSON bruto real com `codigoLinha`/`partida`/`lat` capturado em `CH1` e persistido na BD.
     - **Aba 2 (Normalização P2 · `{O.2.0.1.c}`):** mostrar o banner com `Conversor: ConversorJson` + tempo em ms, a tabela campo-a-campo (`codigoLinha → linhaId`, `partida → horaPartida`, `lat → latitude`) e o JSON `RegistoCanonico`.
     - **Aba 4 (Saída NAP P3):** mostrar o XML **NeTEx** (estático) ou **SIRI** (tempo real) confirmado no NAP.
   - Clicar no filtro rápido **`Falhas NORM`** na tabela e inspecionar uma falha `NORM-001` ou `NORM-002` retida pela barreira de qualidade.

### Passo 2 — Extensibilidade sem alterar código (`RNF08` / `CS4`, ~1 min)
1. Mostrar ou correr `.\scripts\testar_fase2_p4_p5.ps1`:
   - O Administrador regista uma fonte nova via `POST /api/admin/fontes`, que grava em `{O.5.0.1.d}`, audita em `{O.5.0.3.d}` e publica em `map.config.updated`.
   - `n1-ingestao` e todas as réplicas de `n2-validacao` recarregam a cache em memória (`RA3` / `DC6`) e processam a nova fonte de imediato sem reiniciar contentores.

### Passo 3 — Resiliência perante falha do NAP (`RNF04`) e Isolamento Territorial (`RES-O02`, ~1.5 min)
1. Mostrar no Separador 3 (`http://localhost:8089/api/nap/conjuntos`) os pacotes NeTEx/SIRI deduplicados por `conjuntoId` (SHA-256 determinístico).
2. Referir/executar a secção 5 do `.\scripts\testar_integracao_e2e.ps1` (NAP em modo `503` → retenção em `FALHA_RETRY` / `CH4 map.export.nap.retry` → religar NAP → reenvio automático para `CONFIRMADO` com `0` duplicados).
3. No Painel (`http://localhost:8087`), terminar sessão de Admin e entrar como **Técnico de Braga** (`braga@map.pt` / `braga123`) para mostrar que vê **exclusivamente** os dados e rejeições de `AT-BRAGA` em linguagem não técnica (`REQ-US01`, `RES-O02`).

---

## Plano de Contingência em Aula (`RP3`)
- Caso a rede Wi-Fi da sala bloqueie downloads, as imagens Docker já estão construídas localmente (`docker compose --profile app up -d` sem `--build` arranca 100% offline em ~20 s).
- Caso o Docker falhe no portátil principal, utilizar as evidências guardadas em `scripts/resultados_rnf_latest.json` e o vídeo de reserva gravado sobre este mesmo roteiro.

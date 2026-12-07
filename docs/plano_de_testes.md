# Plano de Testes e Medição de RNF — MAP (Módulo de Validação, Qualidade e Tempo Real)

**Projeto:** ACSI M3 — Grupo 4 (MEGSI 26/27)  
**Tarefas:** T33 (Plano — Cleo) e T34 (Medições RNF e Evidências — Domino/Equipa)  
**Versão:** 2.0 (evidências medidas em ambiente Docker a 7 de dezembro de 2026)

---

## 1. Objetivo, Ambiente e Comandos de Reprodução

Este documento regista o plano de testes funcionais, unitários, de integração e de medição de Requisitos Não Funcionais (**RNF01 a RNF08**) e Critérios de Sucesso (**CS1 a CS6**) para o protótipo do Módulo de Validação, Qualidade e Tempo Real do Minho Access Point (MAP). Os valores medidos sustentam diretamente a **Secção 5 do Relatório do M3**.

### Ambiente de Execução Validado
* **Orquestração:** `docker-compose.yml` único (`--profile app`), Apache Kafka 3.8.0 (KRaft, 6 tópicos × 3 partições), PostgreSQL 16 (`db/init.sql`), Java 17, Spring Boot 3.4.0, Apache Camel 4.8.1, `nap-simulado` (`8089`) e nós `N1`–`N7`.
* **Dados de Teste (T08):** `dados-teste/autoridade_a_horarios.csv` (`AT-BRAGA`, 6 registos: 3 válidos + 3 inválidos) e `dados-teste/autoridade_b_horarios.json` (`AT-B`, 4 registos: 2 válidos + 2 inválidos), além do `simulador-eventos` (`20` veículos em `5` rotas).

### Comandos Reproduzíveis
```powershell
# 1. Subir ambiente limpo com schema e seed PostgreSQL
docker compose --profile app down -v
docker compose --profile app up --build -d

# 2. Executar testes integrados E2E da Fase 1 (28 verificacoes)
powershell -ExecutionPolicy Bypass -File .\scripts\testar_integracao_e2e.ps1

# 3. Executar validacao ao vivo da Fase 2 (P4 isolamento + P5 RNF08 — 10 verificacoes)
powershell -ExecutionPolicy Bypass -File .\scripts\testar_fase2_p4_p5.ps1

# 4. Executar bateria formal de medicoes RNF01 a RNF08 (gera scripts/resultados_rnf_latest.json)
powershell -ExecutionPolicy Bypass -File .\scripts\medir_rnf.ps1
```

---

## 2. Testes de Requisitos Não Funcionais (RNF01 a RNF08)

> **Nota sobre parâmetros práticos:** Conforme acordado na equipa, adotou-se **10 eventos/s** como volume base e **50 eventos/s** como pico 5x (`RNF06`), e uma janela acelerada controlada de indisponibilidade do NAP (`15 s`, com retentativas a cada `5 s` parametrizáveis por `NAP_RETRY_INTERVAL_MS`) para comprovar `RNF04` sem perder rigor (o mecanismo de retenção em PostgreSQL + Kafka `map.export.nap.retry` suporta indisponibilidades até 24 h sem perda).

| ID | Princípio / Atributo | Cenário e Procedimento de Teste (`scripts/medir_rnf.ps1`) | Critério de Aceitação (M2 Tabela 4) | Valor Medido (Docker — 07/12/2026) | Estado |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **RNF01** | Responsividade | **1000 submissões** sequenciais em `INT-01` (`POST /api/ingest`) + **100 consultas** autenticadas em `INT-05` (`GET /api/painel/resumo`). | 95% das submissões confirmadas em `≤ 1 s`; 95% das consultas ao painel em `≤ 2 s`. | **INT-01:** `1000/1000` HTTP `202`, média `8,22 ms`, **p95 = `9,73 ms`**, máx `28,74 ms`.<br>**INT-05:** `100/100` HTTP `200`, média `7,83 ms`, **p95 = `10,27 ms`**. | **Aprovado** |
| **RNF02** | Responsividade | Medição direta em PostgreSQL (`timestamp_validacao - timestamp_normalizacao` e `timestamp_validacao - timestamp_evento`) sobre lote estático (`380` reg.) e fluxo tempo real (`50 ev/s`). | Disponível em `≤ 5 s` após receção, com processamento interno `≤ 500 ms` por registo. | **Interno N2:** média `0,11 ms`, **p95 = `0,15 ms`** (em pico 5x: **p95 = `0,54 ms`**).<br>**E2E:** lote 380 **p95 = `1514,50 ms`**; tempo real 5x **p95 = `24,59 ms`**. | **Aprovado** |
| **RNF03** | Resiliência | Submissão de lote misto de **380 registos** (`LOTE-RNF03`: `372` válidos + `8` inválidos com erros sintáticos e semânticos). | Falha de registos não atrasa restantes em `> 5 s`; `0` inválidos chegam a `CH2`/NAP. | **`372/372` válidos**, **`8/8` rejeitados** em `registos_rejeitados`, tempo total do lote = **`2019,2 ms`** (`≤ 5 s`); **`0` inválidos** em `registos_validos`/NAP. | **Aprovado** |
| **RNF04** | Resiliência | NAP colocado em `503` (`POST /api/nap/estado?ativo=false`) durante janela de `15 s`, submissão de conjunto `AT-B`, religação (`ativo=true`) e reenvio forçado com o mesmo `conjuntoId`. | Sem perdas nem duplicados; reenvio após regresso do NAP em `≤ 5 min`. | Conjunto `NAP-NETEX-BAB964C097F0` retido em `FALHA_RETRY`/`CH4` (`3` tentativas) → **`CONFIRMADO` em `2,09 s`** após regresso do NAP; reenvio repetido devolveu **`DUPLICADO_IGNORADO`**. | **Aprovado** |
| **RNF05** | Disponibilidade | Com `2` réplicas ativas (`n2-validacao-1` e `n2-validacao-2`) sob carga contínua (`10 ev/s`), paragem forçada (`docker stop`) de `n2-validacao-2`. | Pipeline continua operacional sem perda de mensagens. | Execução `SIM-4845F15A`: **`114/114` eventos validados (`0` perdas)**; drenagem completa após rebalanceamento do consumer group Kafka em `38,28 s`. | **Aprovado** |
| **RNF06** | Elasticidade e carga | Escalar `--scale n2-validacao=2` (sem alterar código) e gerar pico **5x** (`50 ev/s`, `20` veículos, `5` rotas durante `12 s`). | Suportar `5x` volume base (`50 ev/s`) mantendo `RNF02` (`≤ 500 ms` interno / `≤ 5 s` E2E). | **`605/605` eventos validados (100%)** com 2 réplicas `N2`, interno **p95 = `0,54 ms`**, E2E **p95 = `24,59 ms`**. | **Aprovado** |
| **RNF07** | Orientação a mensagens | Paragem do consumidor `n3-distribuicao` (`docker stop`), submissão de lote (`LOTE-RNF07`), validação da continuidade de P1/P2 e retoma (`docker start`). | 100% assíncrono entre P1–P3; produtor não bloqueia e consumidor retoma sem perdas. | Com `N3` parado: `INT-01` respondeu **`202`**, `N2` validou (`1/1`) e acumulou em `CH2`; após retoma, `N3` exportou e confirmou `NAP-NETEX-71CB634FDA8D` (`CONFIRMADO`). | **Aprovado** |
| **RNF08** | Suportabilidade | Registo em tempo real de novas fontes (`AT-GUIMARAES` na Fase 2 e `AT-FAMALICAO` no benchmark) via `POST /api/admin/fontes` (P5) + propagação em `map.config.updated` + ingestão imediata. | Nova fonte entra em operação apenas por configuração, sem alterar código nem reiniciar. | Registo **`HTTP 201`**, auditoria gravada em `auditoria_config`, evento em `map.config.updated`, ingestão **`HTTP 202`**, validação em `registos_validos` e exportação `NAP-NETEX-27BD0240D78C` (`CONFIRMADO`). | **Aprovado** |

---

## 3. Verificação dos Critérios de Sucesso (CS1 a CS6)

| ID | Critério de Sucesso (M2) | Forma de Verificação no Protótipo | Evidência Obtida | Estado |
| :--- | :--- | :--- | :--- | :---: |
| **CS1** | **Fiabilidade acima do volume** — zero registos inválidos no NAP (`REQ-RE02`, `RES-O03`). | E2E Fase 1 (`testar_integracao_e2e.ps1`) + `RNF03` (`380` reg.) + `RNF04` (falha `503`). | `0%` inválidos exportados; `37/37` válidos na E2E e `372/372` no lote misto entregues sem perdas nem duplicados. | **Aprovado** |
| **CS2** | **Ingestão multientidade e normalização** — múltiplos formatos convertidos para esquema canónico (`UC.1.0`, `UC.2.0.1`). | Lotes CSV (`AT-BRAGA`) e JSON (`AT-B`) submetidos via `INT-01`. | Split correto de CSV e `registos[]` JSON, `idRegisto` SHA-256 determinístico e normalização para `RegistoCanonico` único. | **Aprovado** |
| **CS3** | **Desempenho previsível / tempo real** — disponibilidade `≤ 5 s` e processamento `≤ 500 ms` (`RNF01`, `RNF02`). | Medições `RNF01`, `RNF02` e `RNF06` + `GET /api/consumidores/dados` (`INT-04`). | `p95` ingestão `9,73 ms`, interno `N2` `0,15–0,54 ms`, E2E tempo real `24,59 ms`, `INT-04` autenticado `200 OK`. | **Aprovado** |
| **CS4** | **Prontidão para tempo real e extensibilidade** — nova fonte/comutação apenas por configuração (`RNF08`, `REQ-SU01`). | Registo via `POST /api/admin/fontes` (`AT-GUIMARAES`, `AT-FAMALICAO`) + `map.config.updated`. | Novas fontes ingeridas, validadas e exportadas sem recompilar nem reiniciar contentores. | **Aprovado** |
| **CS5** | **Simulador de mobilidade** — `20` veículos em `5` rotas com cenários `normal`, `atraso` e `dados-em-falta` (`UC.1.1`). | `POST /api/simulador/start` (`10 ev/s` e `50 ev/s`) + `/emitir?cenario=dados-em-falta`. | `605/605` eventos validados a `50 ev/s`; cenário `dados-em-falta` rejeitado (`VAL-SIN-004`). | **Aprovado** |
| **CS6** | **Transparência e isolamento por autoridade** — painel com motivos em linguagem não técnica (`REQ-US01`, `RES-O02`, `REQ-SE01`). | `testar_fase2_p4_p5.ps1` + testes unitários `ControladorPainelTest` + Thymeleaf `/login` e `/painel`. | `AT-BRAGA` vê estritamente `3` aceites / `3` rejeitados (`50%`, `3` exportados NAP) mesmo pedindo `AT-B`; `Pentágono Urbano` tem visão global; motivos claros em português. | **Aprovado** |

---

## 4. Resumo dos Testes Unitários e Integrados (6/6 Serviços)

| Módulo | Ficheiros de Teste | Resultado Maven (Java 17) | Cobertura Principal |
| :--- | :--- | :---: | :--- |
| **P1 — `n1-ingestao`** | `IngestaoControllerTest` | **5/5 OK** | Split JSON `registos[]`, duplicado (`200`), fonte desconhecida (`403 REC-001`), falha Kafka (`503`), SHA-256 determinístico. |
| **P1 — `simulador-eventos`** | `MotorSimulacaoTest` | **3/3 OK** | Contrato v1.0 (`SIMULADOR`, `payloadBruto` string), cenários `atraso`/`dados-em-falta`, loop `50 ev/s` e chave Kafka `idVeiculo`. |
| **P2 — `n2-validacao`** | `PipelineValidacaoTest` | **5/5 OK** | Conversores CSV/JSON/Simulador, erros sintáticos (`VAL-SIN-001/003/004`) e semânticos (`VAL-SEM-001/002`), tradução `REQ-US01`. |
| **P3 — `n3-distribuicao`** | `ExportacaoNapTest`, `ConsumidoresControllerTest` | **5/5 OK** | Agregação + NeTEx/SIRI mínimo, filtro de não-válidos, falha `503` → `CH4` → retry com mesmo `conjuntoId`, auth `X-Consumer-Key` (`401`/`200`). |
| **P3 — `nap-simulado`** | `NapControllerTest` | **4/4 OK** | Receção NeTEx/SIRI, idempotência por `conjuntoId`/`idConjunto` (`DUPLICADO_IGNORADO`), `400` sem ID, modo falha `503` e recuperação. |
| **P4/P5 — `painel-qualidade`** | `ControladorPainelTest`, `ControladorAdminTest` | **10/10 OK** | Isolamento `RES-O02`, bloqueio `403` entre autoridades, RBAC `ADMIN`, criação de fonte/regra/simulador + auditoria + `map.config.updated`. |
| **Integração Docker E2E** | `testar_integracao_e2e.ps1` + `testar_fase2_p4_p5.ps1` | **38/38 PASS** | Fluxo completo P1 → P2 → P3 → NAP + INT-04 (`28/28`) e P4 + P5 ao vivo (`10/10`). |
| **Total Unitários** | **6 serviços** | **32/32 OK** | **100% dos serviços testados e compilados com Java 17.** |

---

## 5. Matrizes para a Secção 5 do Relatório (M3)

### 5.1 Matriz do Reactive Manifesto

| Princípio | RNF Associado | Mecanismo no Protótipo | Resultado / Evidência Medida (07/12/2026) |
| :--- | :--- | :--- | :--- |
| **Responsividade** | RNF01, RNF02 | Confirmação `202 Accepted` antes do processamento (`DC12`), filtros stateless (`DC8`) ligados por canais Camel/Kafka (`DC2`). | **INT-01 p95 = `9,73 ms`** (`1000` req); **INT-05 p95 = `10,27 ms`**; **N2 interno p95 = `0,15–0,54 ms`**; **E2E tempo real p95 = `24,59 ms`**. |
| **Resiliência** | RNF03, RNF04, RNF05 | Rejeição isolada por registo para `CH3` (`DC7`), fila persistente com `conjuntoId` e reenvio em `CH4` (`DC9`), réplicas horizontais (`DC13`). | Lote `380` (`8` inválidos) concluído em `2,02 s` com `0` fugas; falha NAP `503` recuperada em **`2,09 s`** sem duplicados; paragem de `n2-validacao-2` manteve **`114/114` eventos (`0` perdas)**. |
| **Elasticidade** | RNF06 | Filtros stateless replicáveis (`--scale n2-validacao=2`) e particionamento por `idVeiculo`/`autoridadeId` em `3` partições Kafka (`DC8`, `DC13`). | Pico **5x (`50 ev/s`)** com 2 réplicas `N2`: **`605/605` validados**, interno p95 = `0,54 ms`, E2E p95 = `24,59 ms`. |
| **Orientação a Mensagens** | RNF07 | Canais assíncronos Kafka (`CH1`–`CH4`, `map.config.updated`, `map.errors.technical`); falhas de qualidade circulam em `CH3`. | Paragem de `n3-distribuicao` não bloqueou `INT-01` (`202`) nem `N2`; após retoma, `N3` consumiu `CH2` e confirmou `NAP-NETEX-71CB634FDA8D`. |

### 5.2 As 6 Propriedades de *Pipes and Filters* (M2 Sec. 4.2)

| Propriedade | Verificação no Protótipo | Evidência Confirmada |
| :--- | :--- | :--- |
| **1. Entrada e saída bem definidas** | Contratos JSON Schema v1.0 em `docs/contratos/` (`RegistoBruto` → `RegistoCanonico` → `ConjuntoExportacao` NeTEx/SIRI). | Validado nos 32 testes unitários e nas 38 verificações E2E. |
| **2. Ausência de estado partilhado** | Filtros Camel em `n2-validacao` são stateless com `CacheConfiguracao` local atualizada por `map.config.updated`; `registos_validos` é apenas *Data Sink* (e `M01` separou escrita de exportação para `conjuntos_exportacao`). | Comprovado no escalamento horizontal `--scale n2-validacao=2` (`RNF06`) sem conflitos nem *locks*. |
| **3. Comunicação exclusiva por pipes** | Kafka entre pacotes (`CH1` `map.ingest.raw`, `CH2` `map.validated.canonical`, `CH3` `map.rejected`, `CH4` `map.export.nap.retry`) e canais em memória Camel (`direct:normalizar` → `direct:validar-sintaxe` → `direct:validar-semantica`) no nó `N2`. | Latência interna `N2` de **`0,15 ms` (p95)** confirmando ausência de saltos de rede entre filtros. |
| **4. Processamento incremental** | *Splitter* em `IngestaoController` divide CSV por linha e JSON `registos[]` por item; `N2` processa registo a registo em *streaming*. | Lote de `380` registos processado incrementalmente em `2,02 s` com `8` rejeitados desviados sem travar os `372` válidos. |
| **5. Recombinabilidade** | Todos os filtros internos de `N2` operam sobre `RegistoCanonico` único (`DC4`); novas regras entram como beans `RegraValidacaoStrategy` e novos conversores no `RegistryConversores`. | Arquitetura modular confirmada em `PipelineValidacaoRoutes` (um novo filtro como `Filter 3b` insere-se entre `direct:validar-semantica` e `direct:persistir-e-publicar`). |
| **6. Fluxo misto e encaminhamento de erros** | Produtores operam em *Push* (`INT-01`/`INT-02`), consumidores Camel em *Pull* Kafka (*backpressure*), e erros são desviados via `onException` → `kafka:map.rejected` (`Dead-Letter Channel`). | `100%` das rejeições (`REC-*`, `NORM-*`, `VAL-SIN-*`, `VAL-SEM-*`) isoladas em `CH3` e gravadas em `registos_rejeitados` com tradução `REQ-US01`. |

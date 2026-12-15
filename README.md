# MAP — Módulo de Validação, Qualidade e Tempo Real (`acsi-map-m3`)

Protótipo funcional do Momento 3 (ACSI — MEGSI 26/27, Grupo 4), implementado em **Java 17 + Spring Boot 3.4.0 + Apache Camel 4.8.1 + Apache Kafka 3.8.0 (KRaft) + PostgreSQL 16**.

## Arquitetura e Portas

| Nó M2 | Pasta / Serviço | Porta | Responsabilidade (4SRS) |
| :--- | :--- | :---: | :--- |
| **N1** | `n1-ingestao` | `8081` | Ingestão multientidade `INT-01` (`{O.1.0.1.i/c}`, `{O.1.0.3.d}`) |
| **N6** | `simulador-eventos` | `8082` | Simulador sintético `INT-02` (`{O.1.1.2.c}`, `{O.1.1.3.i}`) |
| **N3** | `n3-distribuicao` | `8083` | Exportador NAP `INT-03` (`{O.3.0.1.c/4.d}`) e Distribuidor `INT-04` (`{O.3.1.1.c/i}`) |
| **N2** | `n2-validacao` | `8084` *(interna, replicável)* | Pipeline *Pipes & Filters*: Normalização, Validação Sintática/Semântica e Rejeições (`{O.2.x}`) |
| **N7** | `painel-qualidade` | `8087` | Painel de Qualidade `INT-05` (`P4`: Resumo, Transformação, Rejeitados, Aceites, Auditoria) e Administração Web + REST (`P5`: `/painel/admin`, `/api/admin/*`) |
| **NAP** | `nap-simulado` | `8089` | Recetor NAP/IMT simulado com portal visual (`/`), idempotência por `conjuntoId` e simulação de falha `503` |
| **N4** | `kafka` + `kafka-ui` | `9092` / `8090` | Broker Kafka KRaft (6 tópicos × 3 partições) e UI de inspeção |
| **N5** | `postgres` | `5432` | Base de dados `map_db` inicializada automaticamente por `db/init.sql` |
| **Ref. P2/P3** | `n2-normalizacao` / `n3-exportador` | `8092` / `8093` *(standalone)* | Módulos das tarefas `T12`, `T19`, `T20` e `T22` (Inês Pedroso), integrados na `main` com portas sem colisão, contrato NAP alinhado e testes unitários |

## Documentação Chave

- **Contratos JSON v1.0 e Tópicos Kafka:** [`docs/contratos_dados.md`](docs/contratos_dados.md) e [`docs/contratos/`](docs/contratos/)
- **Esquema PostgreSQL e Seed:** [`db/init.sql`](db/init.sql)
- **Plano de Testes e RNF:** [`docs/plano_de_testes.md`](docs/plano_de_testes.md)
- **Registo de Mudanças (M2 → M3):** [`docs/mudancas.md`](docs/mudancas.md)
- **Registo de Riscos:** [`docs/riscos.md`](docs/riscos.md)
- **Guia de Demonstração ao Vivo (`T36`):** [`docs/guia_demo.md`](docs/guia_demo.md)

## Como Executar (Docker Compose)

1. **Arrancar infraestrutura base (Kafka, tópicos, Kafka UI e PostgreSQL com `db/init.sql`):**
   ```bash
   docker compose up -d
   ```
2. **Arrancar a pilha completa (infraestrutura + todos os 6 microserviços):**
   ```bash
   docker compose --profile app up --build -d
   ```
   *(Para testar elasticidade `RNF06` com 2 réplicas do pipeline: `docker compose --profile app up --build -d --scale n2-validacao=2`)*

### Endereços Rápidos (Pilha Ativa)

- **Painel de Qualidade & Administração (`INT-05`):** `http://localhost:8087` *(Admin: `admin@map.pt` / `admin123`; Técnico Braga: `braga@map.pt` / `braga123`)*
  - Transformação & Pipeline: `http://localhost:8087/painel/transformacao`
  - Administração (Regras & Fontes): `http://localhost:8087/painel/admin`
- **Portal NAP Simulado (`INT-03`):** `http://localhost:8089` *(API JSON: `http://localhost:8089/api/nap/conjuntos`)*
- **Kafka UI (`N4`):** `http://localhost:8090`

## Scripts de Validação e Medição (`scripts/`)

Os scripts PowerShell em `scripts/` executam validações reproduzíveis sobre a pilha Docker ativa:

- [`scripts/demo_transformacao.ps1`](scripts/demo_transformacao.ps1) — Demonstração dedicada da uniformização canónica `{O.2.0.1.c}` (comparação `ANTES` bruto original → conversor `Registry` + latência ms → `DEPOIS` `RegistoCanonico` para CSV, JSON heterogéneo e Tempo Real, além de falhas `NORM-001` e `NORM-002` encaminhadas para `{O.2.1.1.c}`).
- [`scripts/testar_integracao_e2e.ps1`](scripts/testar_integracao_e2e.ps1) — Validação ponta a ponta da Fase 1 (ingestão CSV/JSON, validação, rejeições, simulador em tempo real, exportação NeTEx/SIRI para NAP, retry após `503` e consumo `INT-04`; 28 verificações).
- [`scripts/testar_fase2_p4_p5.ps1`](scripts/testar_fase2_p4_p5.ps1) — Validação funcional da Fase 2 (autenticação, vistas do Painel de Qualidade `P4`, isolamento territorial `RES-O02`, API REST Admin `P5`, auditoria e propagação `map.config.updated`; 10 verificações).
- [`scripts/medir_rnf.ps1`](scripts/medir_rnf.ps1) — Medições formais dos requisitos não funcionais `RNF01–RNF08` (tempos de resposta p95, latência E2E, lote misto, recuperação NAP, elasticidade com `--scale n2-validacao=2`, tolerância a falhas e propagação de regras), guardando os resultados em [`scripts/resultados_rnf_latest.json`](scripts/resultados_rnf_latest.json).

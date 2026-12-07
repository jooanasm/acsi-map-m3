# MAP — Módulo de Validação, Qualidade e Tempo Real (`acsi-map-m3`)

Protótipo funcional do Momento 3 (ACSI — MEGSI 26/27, Grupo 4), implementado em **Java 17 + Spring Boot 3.4.0 + Apache Camel 4.8.1 + Apache Kafka 3.8.0 (KRaft) + PostgreSQL 16**.

## Arquitetura e Portas

| Nó M2 | Pasta / Serviço | Porta | Responsabilidade (4SRS) |
| :--- | :--- | :---: | :--- |
| **N1** | `n1-ingestao` | `8081` | Ingestão multientidade `INT-01` (`{O.1.0.1.i/c}`, `{O.1.0.3.d}`) |
| **N6** | `simulador-eventos` | `8082` | Simulador sintético `INT-02` (`{O.1.1.2.c}`, `{O.1.1.3.i}`) |
| **N3** | `n3-distribuicao` | `8083` | Exportador NAP `INT-03` (`{O.3.0.1.c/4.d}`) e Distribuidor `INT-04` (`{O.3.1.1.c/i}`) |
| **N2** | `n2-validacao` | `8084` *(interna, replicável)* | Pipeline *Pipes & Filters*: Normalização, Validação Sintática/Semântica e Rejeições (`{O.2.x}`) |
| **N7** | `painel-qualidade` | `8087` | Painel de Qualidade `INT-05` (`P4`) e Administração REST (`P5`) |
| **NAP** | `nap-simulado` | `8089` | Recetor NAP/IMT simulado com idempotência por `conjuntoId` e falha `503` |
| **N4** | `kafka` + `kafka-ui` | `9092` / `8090` | Broker Kafka KRaft (6 tópicos × 3 partições) e UI de inspeção |
| **N5** | `postgres` | `5432` | Base de dados `map_db` inicializada automaticamente por `db/init.sql` |

## Documentação Chave

- **Contratos JSON v1.0 e Tópicos Kafka:** [`docs/contratos_dados.md`](docs/contratos_dados.md) e [`docs/contratos/`](docs/contratos/)
- **Esquema PostgreSQL e Seed:** [`db/init.sql`](db/init.sql)
- **Plano de Testes e RNF:** [`docs/plano_de_testes.md`](docs/plano_de_testes.md)
- **Registo de Mudanças (M2 → M3):** [`docs/mudancas.md`](docs/mudancas.md)
- **Registo de Riscos:** [`docs/riscos.md`](docs/riscos.md)

## Como Executar (Docker Compose)

1. **Arrancar infraestrutura base (Kafka, tópicos, Kafka UI e PostgreSQL com `db/init.sql`):**
   ```bash
   docker compose up -d
   ```
2. **Arrancar os serviços da aplicação já disponíveis:**
   ```bash
   docker compose --profile app up --build n1-ingestao simulador-eventos nap-simulado painel-qualidade
   ```
3. **Arrancar a pilha completa (após conclusão de `n2-validacao` e `n3-distribuicao` na Fase 1):**
   ```bash
   docker compose --profile app up --build
   ```
   *(Para testar elasticidade `RNF06` com 2 réplicas do pipeline: `docker compose --profile app up --build --scale n2-validacao=2`)*

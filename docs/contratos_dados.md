# Contratos de Dados JSON e Tópicos Kafka — v1.0 (T06)

**Projeto:** ACSI M3 — Módulo de Validação, Qualidade e Tempo Real do MAP (Grupo 4)  
**Versão:** 1.0 (alinhada com M2, `docs/mudancas.md` M01–M05 e arquitetura unificada do nó `N2`)

Este documento congela os contratos JSON oficiais (esquemas em `docs/contratos/*.schema.json`), os tópicos Apache Kafka, os códigos oficiais de autoridade e o catálogo de códigos de erro usados entre todos os serviços do protótipo.

---

## 1. Códigos Oficiais de Autoridade e Fonte

Todos os serviços (`n1-ingestao`, `simulador-eventos`, `n2-validacao`, `n3-distribuicao`, `painel-qualidade`, `db/init.sql` e `dados-teste/`) utilizam **estritamente** os seguintes identificadores oficiais:

| `autoridadeId` | `idFonte` padrão | Formato de entrada | `tipoFluxo` | Descrição |
| :--- | :--- | :--- | :--- | :--- |
| `AT-BRAGA` | `AT-BRAGA` | `CSV` | `ESTATICO` | Autoridade de Transporte A (Braga) — `dados-teste/autoridade_a_horarios.csv` |
| `AT-B` | `AT-B` | `JSON` | `ESTATICO` | Autoridade de Transporte B — `dados-teste/autoridade_b_horarios.json` |
| `SIMULADOR` | `SIMULADOR` | `SIMULADOR` | `TEMPO_REAL` | Simulador de Mobilidade Sintético (20 veículos em 5 rotas) |
| `DESCONHECIDA` | *(recebido ou `DESCONHECIDA`)* | — | — | Atribuído a rejeições cuja fonte não existe na configuração (`UC.2.1.1`) |

---

## 2. Mapeamento de Canais e Tópicos Apache Kafka

Todos os tópicos são pré-criados pelo serviço `kafka-init` no `docker-compose.yml` com **3 partições** (`KAFKA_AUTO_CREATE_TOPICS_ENABLE=false`), garantindo paralelismo entre réplicas (`RNF06`) e ordenação por chave.

| Canal | Tópico Kafka | Chave Kafka | Produtores (4SRS) | Consumidores (4SRS) | Contrato JSON (Schema) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **CH1** | `map.ingest.raw` | `autoridadeId` | P1: `{O.1.0.1.c}` (`n1-ingestao`), `{O.1.1.2.c}` (`simulador-eventos`) | P2: `{O.2.0.1.c}` (`n2-validacao`) | [`registo-bruto.schema.json`](contratos/registo-bruto.schema.json) |
| **CH2** | `map.validated.canonical` | `autoridadeId` | P2: `{O.2.0.3.c}` (`n2-validacao`) | P3: `{O.3.0.1.c}` Exportador NAP, `{O.3.1.1.c}` Distribuidor (`n3-distribuicao`) | [`registo-canonico.schema.json`](contratos/registo-canonico.schema.json) |
| **CH3** | `map.rejected` | `autoridadeId` | P1: `{O.1.0.1.c}`; P2: `{O.2.0.1.c}`, `{O.2.0.2.c}`, `{O.2.0.3.c}` | P2: `{O.2.1.1.c}` Gestor de Rejeições (`n2-validacao`) | [`registo-rejeitado.schema.json`](contratos/registo-rejeitado.schema.json) |
| **CH4** | `map.export.nap.retry` | `conjuntoId` | P3: `{O.3.0.1.c}` (`n3-distribuicao`) | P3: `{O.3.0.1.c}` (`n3-distribuicao`) | [`conjunto-exportacao.schema.json`](contratos/conjunto-exportacao.schema.json) |
| **CFG** | `map.config.updated` | `entidadeId` | P5: `{O.5.0.1.c}` (`painel-qualidade` / admin REST) | P1 (`n1-ingestao`), P2 (`n2-validacao`) | [`config-update.schema.json`](contratos/config-update.schema.json) |
| **ERR** | `map.errors.technical` | `servico` | P1, P2, P3 (falhas técnicas de infraestrutura/conversão de saída) | Monitorização / logs técnicos | Evento técnico JSON |

> **Pipes internos em `n2-validacao` (M2 Sec. 4.2):** Entre os filtros `{O.2.0.1.c}` (Normalização) → `{O.2.0.2.c}` (Validação Sintática) → `{O.2.0.3.c}` (Validação Semântica) utilizam-se canais Apache Camel em memória (`direct:normalizar` → `direct:validar-sintaxe` → `direct:validar-semantica`), mantendo o processamento interno `<= 500 ms` (`RNF02`).

---

## 3. Especificação e Exemplos dos Contratos JSON

### 3.1 `RegistoBruto` (`map.ingest.raw` — CH1)

Schema oficial: [`docs/contratos/registo-bruto.schema.json`](contratos/registo-bruto.schema.json)

Regra obrigatória: `payloadBruto` é **sempre uma `string`** (uma linha CSV após o *Splitter* ou um objeto JSON serializado). O `n1-ingestao` **tem de dividir** arrays/wrappers (`registos[]`) antes de publicar em `CH1`, gerando um `idRegisto` único por item.

```json
{
  "idRegisto": "a3f1c9b2e8d44f019c7b6a12e4f8d011",
  "idLote": "LOTE-AT-B-20261207-01",
  "idFonte": "AT-B",
  "autoridadeId": "AT-B",
  "formato": "JSON",
  "tipoFluxo": "ESTATICO",
  "cenarioSimulacao": null,
  "timestampRececao": "2026-12-07T15:10:00Z",
  "payloadBruto": "{\"codigoLinha\":\"B10\",\"codigoViagem\":\"VB-101\",\"codigoParagem\":\"PB-01\",\"partida\":\"07:30:00\",\"chegada\":\"07:50:00\",\"lat\":41.4425,\"lon\":-8.2918}"
}
```

### 3.2 `RegistoCanonico` (`map.validated.canonical` — CH2)

Schema oficial: [`docs/contratos/registo-canonico.schema.json`](contratos/registo-canonico.schema.json)

Materializa a decisão **DC4** (esquema canónico único) com discriminador `tipoFluxo`:

- **`ESTATICO`** (exportação **NeTEx**): exige `viagemId`, `paragemId`, `horaPartida`, `horaChegada`.
- **`TEMPO_REAL`** (exportação **SIRI**): exige `idVeiculo`, `velocidadeKmh` (e opcionalmente `atrasoSegundos`).

**Exemplo `ESTATICO` (`AT-BRAGA`):**
```json
{
  "idRegisto": "a3f1c9b2e8d44f019c7b6a12e4f8d011",
  "idLote": "LOTE-AT-BRAGA-01",
  "idFonte": "AT-BRAGA",
  "autoridadeId": "AT-BRAGA",
  "tipoFluxo": "ESTATICO",
  "linhaId": "L01",
  "viagemId": "V1001",
  "paragemId": "P01",
  "horaPartida": "08:00:00",
  "horaChegada": "08:15:00",
  "idVeiculo": null,
  "velocidadeKmh": null,
  "atrasoSegundos": null,
  "latitude": 41.5454,
  "longitude": -8.4265,
  "timestampEvento": "2026-12-07T15:10:00Z",
  "timestampNormalizacao": "2026-12-07T15:10:00.120Z",
  "timestampValidacao": "2026-12-07T15:10:00.155Z",
  "estadoValidacao": "VALIDO"
}
```

**Exemplo `TEMPO_REAL` (`SIMULADOR`):**
```json
{
  "idRegisto": "f92e41b0c7d3421a8b5e11c0a9d22104",
  "idLote": "SIM-RUN-20261207-01",
  "idFonte": "SIMULADOR",
  "autoridadeId": "SIMULADOR",
  "tipoFluxo": "TEMPO_REAL",
  "linhaId": "BRAGA-CENTRO",
  "viagemId": null,
  "paragemId": null,
  "horaPartida": null,
  "horaChegada": null,
  "idVeiculo": "VEIC-01",
  "velocidadeKmh": 42.5,
  "atrasoSegundos": 180,
  "latitude": 41.5512,
  "longitude": -8.4219,
  "timestampEvento": "2026-12-07T15:10:05Z",
  "timestampNormalizacao": "2026-12-07T15:10:05.040Z",
  "timestampValidacao": "2026-12-07T15:10:05.075Z",
  "estadoValidacao": "VALIDO"
}
```

### 3.3 `RegistoRejeitado` (`map.rejected` — CH3)

Schema oficial: [`docs/contratos/registo-rejeitado.schema.json`](contratos/registo-rejeitado.schema.json)

```json
{
  "idRejeicao": "rejeicao-99a01b22",
  "idRegisto": "c18e2b77f01a",
  "idLote": "LOTE-AT-BRAGA-01",
  "idFonte": "AT-BRAGA",
  "autoridadeId": "AT-BRAGA",
  "faseFalha": "VALIDACAO_SEMANTICA",
  "codigoRegra": "VAL-SEM-001",
  "campoAfetado": "horaChegada",
  "motivoTecnico": "horaChegada (11:15:00) anterior ou igual a horaPartida (11:30:00)",
  "motivoNaoTecnico": "A hora de chegada indicada e anterior a hora de partida.",
  "origemDesconhecida": false,
  "payloadOriginal": "AT-BRAGA,L03,V3002,P09,11:30:00,11:15:00,41.5480,-8.4180",
  "dataHoraRejeicao": "2026-12-07T15:10:00.200Z"
}
```

### 3.4 `ConjuntoExportacao` (`map.export.nap.retry` — CH4 e `INT-03`)

Schema oficial: [`docs/contratos/conjunto-exportacao.schema.json`](contratos/conjunto-exportacao.schema.json)

O campo oficial de idempotência é **`conjuntoId`** (alinhado com `nap-simulado` T21 e `docs/plano_de_testes.md` T33). O `n3-distribuicao` envia-o no corpo JSON e também no header HTTP `Idempotency-Key`.

```json
{
  "conjuntoId": "NAP-NETEX-20261207-0001",
  "autoridadeId": "AT-BRAGA",
  "formato": "NETEX",
  "tipoFluxo": "ESTATICO",
  "versaoSchema": "1.0-min",
  "totalRegistos": 3,
  "idsRegistos": ["id-1", "id-2", "id-3"],
  "payloadFormatado": "<PublicationDelivery version=\"1.0-min\">...</PublicationDelivery>",
  "tentativas": 1,
  "estadoEnvio": "PENDENTE",
  "ultimoErro": null,
  "timestampGeracao": "2026-12-07T15:10:10Z",
  "timestampConfirmacao": null
}
```

### 3.5 `ConfigUpdateEvent` (`map.config.updated` — CFG)

Schema oficial: [`docs/contratos/config-update.schema.json`](contratos/config-update.schema.json)

```json
{
  "eventoId": "cfg-20261207-01",
  "tipoAlteracao": "FONTE_ATUALIZADA",
  "entidadeId": "AT-GUIMARAES",
  "administrador": "admin@map.pt",
  "detalhes": { "formato": "CSV", "ativa": true },
  "timestampAlteracao": "2026-12-07T15:20:00Z"
}
```

---

## 4. Catálogo Oficial de Códigos de Regra e Tradução Não Técnica (`REQ-US01`)

| Código | Fase | Campo típico | Tradução não técnica padrão (Painel P4) |
| :--- | :--- | :--- | :--- |
| `REC-001` | `INGESTAO` | `X-Fonte-Id` | A entidade emissora nao esta registada ou encontra-se inativa no sistema. |
| `REC-002` | `INGESTAO` | `payload` | O ficheiro ou lote submetido encontra-se vazio ou num formato ilegivel. |
| `NORM-001` | `NORMALIZACAO` | `formato` | O formato dos dados submetidos ainda nao possui um conversor configurado. |
| `NORM-002` | `NORMALIZACAO` | `payloadBruto` | Nao foi possivel interpretar a estrutura do registo submetido. |
| `VAL-SIN-001` | `VALIDACAO_SINTATICA` | `linhaId` | Falta identificar a linha ou rota de transporte neste registo. |
| `VAL-SIN-002` | `VALIDACAO_SINTATICA` | `viagemId` / `paragemId` | Faltam dados obrigatorios da viagem ou da paragem. |
| `VAL-SIN-003` | `VALIDACAO_SINTATICA` | `horaPartida` / `horaChegada` | O formato da hora e invalido; utilize HH:MM:SS (ex.: 08:30:00). |
| `VAL-SIN-004` | `VALIDACAO_SINTATICA` | `latitude` / `longitude` | Faltam coordenadas geograficas validas neste registo. |
| `VAL-SIN-005` | `VALIDACAO_SINTATICA` | `idVeiculo` / `velocidadeKmh` | Faltam dados obrigatorios do veiculo ou da velocidade no evento em tempo real. |
| `VAL-SEM-001` | `VALIDACAO_SEMANTICA` | `horaChegada` | A hora de chegada indicada e anterior ou igual a hora de partida. |
| `VAL-SEM-002` | `VALIDACAO_SEMANTICA` | `latitude` / `longitude` | As coordenadas geograficas estao fora da area geografica valida do Minho/Portugal. |
| `VAL-SEM-003` | `VALIDACAO_SEMANTICA` | `velocidadeKmh` | A velocidade registada excede o limite operacional plausivel para transporte publico. |
| `VAL-SEM-004` | `VALIDACAO_SEMANTICA` | `timestampEvento` | A data/hora do evento e incoerente (no futuro ou fora da janela admitida). |

---

## 5. Rastreabilidade MDA (4SRS → UML → Contratos → Código)

Conforme decisão da equipa para o M3, os DTOs Java são mantidos manualmente em cada serviço (sem dependência de geração de código em tempo de build), assegurando rastreabilidade explícita e auditável:

1. **Requisitos / 4SRS (`M2`)**: objetos `{O.x.y.z}` e canais `CH1`–`CH4`.
2. **Conceção Detalhada (`UML` em `docs/`)**: classes de domínio e diagramas de sequência por pacote.
3. **Contratos Formais (`docs/contratos/*.schema.json`)**: especificação rigorosa dos payloads entre nós.
4. **Implementação (`Java 17` + `Spring Boot 3.4.0` + `Apache Camel 4.8.1`)**: `record`s e rotas mapeados 1:1 com os schemas e os identificadores `{O.x.y.z}`.

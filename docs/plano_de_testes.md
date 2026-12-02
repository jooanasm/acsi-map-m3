# Plano de Testes e Medição de RNF — MAP (Módulo de Validação, Qualidade e Tempo Real)

**Projeto:** ACSI M3 — Grupo 4 (MEGSI 26/27)  
**Tarefa:** T33 (Dono: Cleo | Revisor: Domino)  
**Versão:** 1.0 (dezembro 2026)  

---

## 1. Objetivo e Âmbito

Este documento define o plano de testes funcionais, de integração e de medição de Requisitos Não Funcionais (**RNF01 a RNF08**) e Critérios de Sucesso (**CS1 a CS6**) para o protótipo do Módulo de Validação, Qualidade e Tempo Real do Minho Access Point (MAP).

Os resultados medidos sobre a versão candidata congelada (MS3) serão registados nas colunas de evidência deste plano e transpostos para a **Secção 5 do Relatório do M3**, incluindo a matriz do *Reactive Manifesto* e a verificação das seis propriedades do padrão *Pipes and Filters*.

### Ambiente de Execução
* **Orquestração:** Docker Compose único (Apache Kafka com tópicos de pelo menos 3 partições, PostgreSQL, NAP Simulado na porta `8089` e nós `N1` a `N7`).
* **Dados de Teste (T08):** Lotes CSV e JSON de 2 autoridades (`AT-BRAGA` e autoridade B) com registos válidos e inválidos propositados, além de eventos em tempo real gerados pelo Simulador (20 veículos em 5 rotas).

---

## 2. Testes de Requisitos Não Funcionais (RNF01 a RNF08)

> **Nota sobre parâmetros de referência (Secção 14 do Plano M3):** Confirmar com a equipa antes de MS3 o volume base oficial do RNF06 ($10\text{ eventos/s}$ base $\to 50\text{ eventos/s}$ em pico 5x) e a duração prática da indisponibilidade do NAP no ensaio do RNF04 (requisito de $24\text{ h}$ vs. ensaio de $1\text{ h}$ ou janela acelerada).

| ID | Princípio / Atributo | Cenário e Procedimento de Teste (M2 Sec. 4.1 + Fichas) | Critério de Aceitação (M2 Tabela 4) | Valor Medido (MS3) | Estado |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **RNF01** | Responsividade | Enviar **1000 submissões** nas interfaces `INT-01` e `INT-02` e medir o percentil 95 do tempo de confirmação (antes do processamento). Medir também o tempo de resposta das consultas ao Painel (`INT-05`). | $95\%$ das submissões confirmadas em $\le 1\text{ s}$; $95\%$ das consultas ao painel respondem em $\le 2\text{ s}$. | *A medir* | Pendente |
| **RNF02** | Responsividade | Injetar registos estáticos e eventos do simulador em `CH1` (`map.ingest.raw`) e medir o tempo interno de processamento nos filtros `N2` e o tempo total até publicação em `CH2` (`map.validated.canonical`). | Disponível em $\le 5\text{ s}$ após a receção, com processamento interno $\le 500\text{ ms}$ por registo. | *A medir* | Pendente |
| **RNF03** | Resiliência | Enviar um lote com registos corrompidos/inválidos misturados (ex.: lote de **380 registos com 8 inválidos** ou lote com 1 registo corrompido) e medir o atraso dos restantes registos válidos. | A falha de um registo ou fonte não atrasa os restantes em mais de $5\text{ s}$; $0$ registos inválidos chegam a `CH2`/NAP. | *A medir* | Pendente |
| **RNF04** | Resiliência | Desligar o NAP Simulado (`POST /api/nap/estado?ativo=false` $\to$ `HTTP 503`) durante a janela de teste ($1\text{ h}$ no teste M2 / janela acordada) e voltar a ligar (`ativo=true`). Forçar também reenvio com o mesmo `conjuntoId`. | Com o NAP indisponível até $24\text{ h}$, nenhum conjunto válido se perde ou duplica (`duplicadosDetetados` registados), e o reenvio começa em $\le 5\text{ min}$ após o regresso. | *A medir* | Pendente |
| **RNF05** | Disponibilidade | Com réplicas ativas no Docker Compose (`N1`–`N5`), **parar uma réplica** durante a execução do fluxo e verificar a continuidade do serviço. | Pipeline de ingestão, validação e exportação continua operacional ($\ge 99,5\%$ de disponibilidade). | *A medir* | Pendente |
| **RNF06** | Elasticidade e carga | Gerar **5 vezes o volume base** (base: $10\text{ eventos/s} \to 50\text{ eventos/s}$), acrescentar réplicas do nó `N2` (sem alterar código) e medir a latência. | Suporta 5x o volume base mantendo o **RNF02** ($\le 5\text{ s}$ total / $\le 500\text{ ms}$ interno), apenas acrescentando réplicas. | *A medir* | Pendente |
| **RNF07** | Orientação a mensagens | **Parar um consumidor** (ex.: Gestor de Rejeições `{O.2.1.1.c}`) enquanto o produtor continua a enviar lotes com registos válidos e inválidos. | $100\%$ da comunicação entre P1, P2 e P3 é assíncrona; o produtor continua sem bloqueio e as falhas acumulam-se em `CH3` (`map.rejected`) como mensagens. | *A medir* | Pendente |
| **RNF08** | Suportabilidade | Registar uma **nova fonte** ou ajustar um formato/regra no repositório de configuração (`{O.5.0.1.d}` / ficheiro de configuração) e submeter dados dessa fonte. | Nova fonte ou formato entra em funcionamento apenas por configuração, sem alterar código. | *A medir* | Pendente |

---

## 3. Verificação dos Critérios de Sucesso (CS1 a CS6)

| ID | Critério de Sucesso (M2) | Forma de Verificação no Protótipo | Evidência Esperada | Estado |
| :--- | :--- | :--- | :--- | :--- |
| **CS1** | **Fiabilidade acima do volume** — nenhum registo inválido chega ao NAP (`REQ-RE02`, `RES-003`, `RNF05`). | Lotes com erros sintáticos e semânticos + falha do NAP (`503`) e reenvio. | $0\%$ de registos inválidos exportados para o NAP; $100\%$ dos válidos entregues sem perdas nem duplicados. | Pendente |
| **CS2** | **Ingestão multientidade e normalização** — múltiplos formatos convertidos para esquema canónico (`UC.1.0`, `UC.2.0.1`). | Submissão de lotes CSV e JSON de 2 autoridades distintas via `INT-01`. | Todos os registos válidos convertidos para o esquema canónico único com `registoId` determinístico (SHA-256). | Pendente |
| **CS3** | **Desempenho previsível / tempo real** — disponibilidade $\le 5\text{ s}$ e processamento $\le 500\text{ ms}$ (`RNF01`, `RNF02`). | Medição de latência na ingestão (`INT-01`/`INT-02`), validação (`N2`) e disponibilização (`CH2`). | Cumprimento dos limites de $\le 1\text{ s}$ (confirmação), $\le 500\text{ ms}$ (interno) e $\le 5\text{ s}$ (disponível). | Pendente |
| **CS4** | **Prontidão para tempo real e extensibilidade** — comutação de fonte sintética para real apenas por configuração (`RNF08`, `REQ-SU01`). | Registo/alteração de fonte e conversor em configuração sem recompilar o pipeline. | Nova fonte passa pelo mesmo pipeline sem alterações de código. | Pendente |
| **CS5** | **Simulador de mobilidade** — **20 veículos em 5 rotas** com cenários de atraso e dados em falta (`RNF06`, `UC.1.1`). | Arranque do Simulador com 20 veículos/5 rotas e ativação dos cenários `ATRASO` e `DADOS_EM_FALTA`. | Eventos gerados continuamente, anomalias detetadas e elasticidade validada em pico 5x. | Pendente |
| **CS6** | **Transparência e isolamento por autoridade** — painel com motivos em linguagem não técnica (`REQ-F07`, `REQ-US01`, `RES-002`, `REQ-SE01`). | Login no Painel (`P4`) com Autoridade A, Autoridade B e Pentágono Urbano; filtros por data, fonte e motivo. | Autoridade A só vê os seus dados/rejeições com explicação não técnica; Pentágono Urbano tem visão global. | Pendente |

---

## 4. Testes Funcionais e de Integração por Pacote

| Módulo | Casos de Teste Principais | Responsável |
| :--- | :--- | :--- |
| **P1 — Ingestão e Simulador** | Aceitação de lote válido (`202`); recusa de fonte desconhecida (`REC-001`), lote vazio/corrompido (`REC-002`); reenvio de lote duplicado (`DUPLICADO`); arranque/paragem do simulador com cenários `ATRASO` e `DADOS_EM_FALTA`. | Domino (T11) |
| **P2 — Normalização, Validação e Rejeições** | Conversão CSV, JSON e Simulador; `upsert` idempotente por `registoId`; evento atrasado não sobrescreve posição atual (`ocorridoEm`); deduplicação de rejeições por `mensagemId`; tradução de `codigoRegra` para linguagem simples. | Dorami / Dino (T18) |
| **P3 — Exportação e NAP Simulado** | Agregação em conjuntos (`conjuntoId`); geração de templates mínimos `NeTEx`/`SIRI`; `POST /api/nap/conjuntos` (`ACEITE` vs `DUPLICADO_IGNORADO`); `POST /api/nap/estado?ativo=false` (`503`); reenvio a partir de `map.export.nap.retry`. | Dorami / Cleo / Dino (T24) |
| **P4 — Painel de Qualidade** | Login/seleção de perfil (`REQ-SE01`); isolamento territorial entre Autoridade A e Autoridade B (`RES-002`); filtros por data, autoridade e motivo; detalhe da rejeição; coerência das métricas (`totalAceites`, `totalRejeitados`, `totalExportadosNAP`). | Cleo (T28) |
| **Integração Ponta a Ponta** | (1) Lote misto com 1+ registos inválidos; (2) NAP em baixo e recuperação; (3) Pico de eventos do simulador. | Domino (T34) |

---

## 5. Matrizes para a Secção 5 do Relatório (M3)

### 5.1 Matriz do Reactive Manifesto

| Princípio | RNF Associado | Mecanismo no Protótipo | Resultado / Evidência (MS3) |
| :--- | :--- | :--- | :--- |
| **Responsividade** | RNF01, RNF02 | Confirmação `202 Accepted` antes do processamento (`DC12`), filtros pequenos e sem estado (`DC8`) ligados por canais assíncronos (`DC2`). | *A preencher* |
| **Resiliência** | RNF03, RNF04, RNF05 | Rejeição por registo para `CH3` (`DC7`), fila persistente com `conjuntoId` e reenvio (`DC9`), réplicas por nó (`DC13`). | *A preencher* |
| **Elasticidade** | RNF06 | Filtros *stateless* replicáveis no nó `N2` e carga repartida por partições Kafka (`DC8`, `DC13`). | *A preencher* |
| **Orientação a Mensagens** | RNF07 | Canais assíncronos entre P1, P2 e P3 (`CH1` a `CH4`, `DC2`); as falhas de dados circulam também como mensagens (`CH3`). | *A preencher* |

### 5.2 As 6 Propriedades de *Pipes and Filters* (M2 Sec. 4.2)

| Propriedade | Verificação no Protótipo | Evidência (MS3) |
| :--- | :--- | :--- |
| **1. Entrada e saída bem definidas** | Cada filtro tem contrato estrito: Filter 1 emite Esquema Canónico Único; Filters 2 e 3 consomem/produzem o mesmo esquema; Filter 4 emite `NeTEx`/`SIRI`. | *A preencher* |
| **2. Ausência de estado partilhado** | Filtros Camel *stateless* com cache de leitura local de `{O.5.0.1.d}`; `{O.2.0.4.d}` atua apenas como persistência final (*Data Sink*), nunca como memória partilhada entre filtros. | *A preencher* |
| **3. Comunicação exclusiva por pipes** | Filtros não invocam métodos uns dos outros; comunicação por tópicos Kafka entre pacotes (`CH1`, `CH2`) e canais em memória Camel (`SEDA`/`Direct`) no nó `N2`. | *A preencher* |
| **4. Processamento incremental** | *Splitter* em `{O.1.0.1.c}` divide o lote em registos individuais; o pipeline processa registo a registo em *streaming* contínuo sem esperar pelo fim do lote. | *A preencher* |
| **5. Recombinabilidade** | O Esquema Canónico Único permite inserir novos filtros (ex.: Filtro de Anonimização RGPD `Filter 3b`) sem alterar código dos filtros adjacentes. | *A preencher* |
| **6. Fluxo misto e encaminhamento de erros** | Fontes operam em *Push* e filtros consomem Kafka em *Pull* (*backpressure*); registos inválidos são desviados via *Dead-Letter Channel* (`CH3`) para `{O.2.1.2.d}` sem parar o pipeline. | *A preencher* |
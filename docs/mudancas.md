# Registo de Decisões e Mudanças (M2 → M3)

| ID | Data | Alteração / Decisão | Justificação | Módulos Afetados |
| :--- | :--- | :--- | :--- | :--- |
| **M01** | 25/11/2026 | Mover o estado "exportado" de `{O.2.0.4.d}` para `{O.3.0.4.d}`. | Garantir dono único por repositório (*Pipes and Filters*), evitando que `{O.2.0.3.c}` e `{O.3.0.1.c}` escrevam na mesma base de dados. | P2, P3, P4 |
| **M02** | 25/11/2026 | Formalização dos tópicos Kafka: `map.rejected`, `map.config.updated` e `map.errors.technical`. | Separar erros de qualidade de dados (rejeições) de falhas técnicas e suportar atualização dinâmica de regras. | P1, P2, P3, P5 |
| **M03** | 25/11/2026 | Regra de fecho de conjuntos NAP: 500 registos ou 30 s para dados estáticos (NeTEx); até 5 s para posições em tempo real (SIRI). | Cumprir o requisito de latência `RNF02` ($\le 5\text{ s}$) para tempo real sem comprometer o agrupamento de lotes estáticos. | P3 (`{O.3.0.1.c}`) |

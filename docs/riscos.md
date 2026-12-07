# Registo de Riscos – M3 (MAP)

| ID | Risco | Probabilidade | Impacto | Mitigação | Estado |
| :--- | :--- | :---: | :---: | :--- | :--- |
| **RP1** | Complexidade ou problemas de configuração do Apache Camel e Apache Kafka no ambiente Docker. | Média | Alto | Validar o `docker-compose.yml` e as rotas base logo na fase inicial com mensagens de teste simples. | Mitigado |
| **RP2** | Divergência de contratos de dados (JSON/CSV) e nomes de tópicos/canais entre os módulos P1, P2, P3, P4 e P5. | Média | Alto | Centralizar esquemas de exemplo e nomes de tópicos em `contratos/` e rever em conjunto antes de codificar. | Mitigado |
| **RP3** | Falhas na comunicação ou inconsistência entre os objetos do 4SRS e a implementação concreta em Java. | Média | Médio | Mapear explicitamente cada classe/serviço aos respetivos identificadores `{O.x.y.z}` durante a conceção e revisão de PRs. | Mitigado |
| **RP4** | Atrasos na integração entre módulos (ex.: dependência de perfis/acessos ou de tópicos/repositórios entre colegas). | Média | Alto | Definir interfaces/stubs mínimos cedo e trabalhar em branches/PRs pequenos com atualizações frequentes no Kanban. | Aberto |
| **RP5** | Problemas de desempenho ou latência na ingestão/exportação (afetando requisitos como `RNF02` e fecho de lotes). | Baixa | Alto | Testar lotes com volumes representativos e verificar tempos de resposta e regras de fecho de conjuntos/janelas. | Controlado |
| **RP6** | Perda ou duplicação de mensagens em caso de paragem de serviços, falhas de rede ou reentregas no Kafka. | Média | Alto | Aplicar chaves determinísticas de idempotência (`registoId`/`loteId`), canais de rejeição (`map.rejected` / erros técnicos) e testes de falha/reenvio. | Mitigado |
| **RP7** | Fuga de dados entre autoridades no Painel de Qualidade Web (falha no isolamento territorial `RES-O02`). | Baixa | Alto | Centralizar a validação do âmbito de autoridade no `ControladorAcessos` / `ControladorPainel` e testar explicitamente perfis restritos vs. global. | Controlado |
| **RP8** | Atraso na consolidação do relatório SDD, diagramas e evidências de testes face aos prazos das entregas/demonstração. | Média | Médio | Preencher as secções do relatório de forma incremental à medida que cada tarefa/diagrama fica concluído e manter uma demonstração/vídeo de contingência. | Aberto |

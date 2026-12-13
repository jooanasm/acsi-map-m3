# Contratos de Dados JSON e Tópicos Kafka (T06)

Este documento define os contratos de dados (JSON Schemas) e o mapeamento dos canais assíncronos (Apache Kafka) utilizados na arquitetura *Pipes and Filters* da Plataforma de Mobilidade (MAP).

---

## 1. Mapeamento de Canais e Tópicos Kafka

| Canal | Tópico Kafka | Produtores | Consumidores | Contrato JSON (DTO) |
| :--- | :--- | :--- | :--- | :--- |
| **CH1** | `map.ingest.raw` | `P1` (`ControladorRececao`, `MotorSimulacao`) | `P2` (`NormalizadorDados`) | `RegistoBruto` |
| **CH2** | `map.validated.canonical` | `P2` (`MotorValidacaoSemantica`) | `P3` (`ExportadorNap`), `P2` (`Persistencia`) | `RegistoCanonico` |
| **CH3** | `map.rejected` | `P2` (Filtros de Normalização e Validação) | `P2` (`GestorRejeicoes`) | `RegistoRejeitado` |
| **CH4** | `map.export.nap.retry` | `P3` (`FilaPersistenteExportacao`) | `P3` (`ExportadorNap`) | `ConjuntoExportacao` |

---

## 2. Especificação dos Contratos JSON

### 2.1. `RegistoBruto` (`map.ingest.raw` — CH1)
Representa cada registo individual extraído após a receção e divisão (*Splitter*) de um lote submetido por uma Autoridade de Transportes ou gerado pelo simulador.

```json
{
  "$schema": "[https://json-schema.org/draft/2020-12/schema](https://json-schema.org/draft/2020-12/schema)",
  "title": "RegistoBruto",
  "type": "object",
  "required": [
    "idRegisto",
    "idLote",
    "idFonte",
    "formato",
    "timestampRececao",
    "payloadBruto"
  ],
  "properties": {
    "idRegisto": {
      "type": "string",
      "format": "uuid",
      "description": "Identificador único do registo individual"
    },
    "idLote": {
      "type": "string",
      "format": "uuid",
      "description": "Identificador do lote de ingestão de origem"
    },
    "idFonte": {
      "type": "string",
      "description": "Identificador da Autoridade de Transportes ou Operador"
    },
    "formato": {
      "type": "string",
      "enum": ["CSV", "JSON", "GTFS", "SIMULADOR"],
      "description": "Formato original dos dados submetidos"
    },
    "timestampRececao": {
      "type": "string",
      "format": "date-time",
      "description": "Data e hora UTC da receção na plataforma"
    },
    "payloadBruto": {
      "type": "string",
      "description": "Conteúdo original em bruto antes da normalização"
    }
  }
}

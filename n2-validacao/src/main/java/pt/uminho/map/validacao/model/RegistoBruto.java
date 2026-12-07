package pt.uminho.map.validacao.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RegistoBruto(
        String idRegisto,
        String idLote,
        String idFonte,
        String autoridadeId,
        String formato,
        String tipoFluxo,
        String cenarioSimulacao,
        String timestampRececao,
        String payloadBruto
) {
    public String autoridadeEfetiva() {
        if (autoridadeId != null && !autoridadeId.isBlank()) {
            return autoridadeId;
        }
        return (idFonte != null && !idFonte.isBlank()) ? idFonte : "DESCONHECIDA";
    }
}

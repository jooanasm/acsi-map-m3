package pt.uminho.map.validacao.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RegistoRejeitado(
        String idRejeicao,
        String idRegisto,
        String idLote,
        String idFonte,
        String autoridadeId,
        String faseFalha,
        String codigoRegra,
        String campoAfetado,
        String motivoTecnico,
        String motivoNaoTecnico,
        boolean origemDesconhecida,
        String payloadOriginal,
        String dataHoraRejeicao
) {}

package pt.uminho.map.painel.painel;

public record RegistoRejeicaoView(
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

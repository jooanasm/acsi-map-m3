package pt.uminho.map.painel.painel;

public record RejeicaoAgrupadaView(
        String autoridadeId,
        String codigoRegra,
        String faseFalha,
        String campoAfetado,
        String motivoNaoTecnico,
        long ocorrencias,
        String exemploLote,
        String exemploRegistoId,
        String exemploRejeicaoId,
        String ultimaOcorrencia
) {}

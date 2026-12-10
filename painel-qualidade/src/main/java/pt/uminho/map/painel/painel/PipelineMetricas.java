package pt.uminho.map.painel.painel;

public record PipelineMetricas(
        long totalRecebidosP1,
        long totalLotesP1,
        long totalNormalizadosP2,
        long retidosAntesNormalizacao,
        long totalValidosP2,
        long rejeitadosValidacaoP2,
        long totalRejeitadosP2,
        long totalExportadosP3,
        long conjuntosConfirmadosP3,
        long conjuntosNetexP3,
        long conjuntosSiriP3
) {}

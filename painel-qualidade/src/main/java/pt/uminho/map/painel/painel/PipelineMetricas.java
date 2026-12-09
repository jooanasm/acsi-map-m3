package pt.uminho.map.painel.painel;

public record PipelineMetricas(
        long totalRecebidosP1,
        long totalLotesP1,
        long totalNormalizadosP2,
        long totalValidosP2,
        long totalRejeitadosP2,
        long totalExportadosP3,
        long conjuntosConfirmadosP3
) {}

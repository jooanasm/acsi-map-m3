package pt.uminho.map.ingestao;

public record FonteConfig(
        String idFonte,
        String autoridadeId,
        String tipoFluxo,
        String formatoOrigem,
        boolean ativa
) {}

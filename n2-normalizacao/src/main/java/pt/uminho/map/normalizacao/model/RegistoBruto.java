package pt.uminho.map.normalizacao.model;

public record RegistoBruto(
        String idRegisto,
        String idLote,
        String idFonte,
        String formato,
        String timestampRececao,
        String payloadBruto
) {}
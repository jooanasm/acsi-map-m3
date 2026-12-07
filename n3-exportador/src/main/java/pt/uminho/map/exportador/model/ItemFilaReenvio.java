package pt.uminho.map.exportador.model;

public record ItemFilaReenvio(
        ConjuntoExportacao conjunto,
        String payloadXml,
        int tentativas,
        String ultimoErro,
        String ultimaTentativa
) {}
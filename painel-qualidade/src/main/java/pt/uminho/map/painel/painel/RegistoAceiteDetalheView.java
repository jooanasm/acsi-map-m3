package pt.uminho.map.painel.painel;

public record RegistoAceiteDetalheView(
        String idRegisto,
        String idLote,
        String idFonte,
        String autoridadeId,
        String tipoFluxo,
        String linhaId,
        String viagemId,
        String paragemId,
        String horaPartida,
        String horaChegada,
        String idVeiculo,
        Double velocidadeKmh,
        Integer atrasoSegundos,
        Double latitude,
        Double longitude,
        String timestampEvento,
        String timestampValidacao,
        String estadoExportacaoNap,
        String formatoNap,
        String conjuntoId
) {}

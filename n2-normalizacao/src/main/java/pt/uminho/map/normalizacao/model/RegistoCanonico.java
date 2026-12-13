package pt.uminho.map.normalizacao.model;

import java.time.Instant;

public record RegistoCanonico(
        String idRegisto,
        String idLote,
        String autoridadeId,
        String linhaId,
        String viagemId,
        String paragemId,
        String horaPartida,
        String horaChegada,
        Double latitude,
        Double longitude,
        String timestampNormalizacao
) {
    public static RegistoCanonico criar(
            String idRegisto, String idLote, String autoridadeId,
            String linhaId, String viagemId, String paragemId,
            String horaPartida, String horaChegada,
            Double latitude, Double longitude) {
        return new RegistoCanonico(
                idRegisto, idLote, autoridadeId, linhaId, viagemId, paragemId,
                horaPartida, horaChegada, latitude, longitude,
                Instant.now().toString()
        );
    }
}
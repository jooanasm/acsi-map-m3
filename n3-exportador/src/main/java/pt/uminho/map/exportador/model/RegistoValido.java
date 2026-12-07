package pt.uminho.map.exportador.model;

public record RegistoValido(
        String idRegisto,
        String idLote,
        String autoridadeId,
        String tipoDados, // "ESTATICO" (NeTEx) ou "TEMPO_REAL" (SIRI)
        String linhaId,
        String viagemId,
        String paragemId,
        String horaPartida,
        String horaChegada,
        Double latitude,
        Double longitude
) {}
package pt.uminho.map.validacao.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

/**
 * Esquema Canonico Unico (DC4 / registo-canonico.schema.json v1.0).
 * Suporta dados estaticos (tipoFluxo=ESTATICO -> NeTEx) e eventos tempo real (tipoFluxo=TEMPO_REAL -> SIRI).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RegistoCanonico(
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
        String timestampNormalizacao,
        String timestampValidacao,
        String estadoValidacao
) {
    public static RegistoCanonico criarEstatico(
            String idRegisto, String idLote, String idFonte, String autoridadeId,
            String linhaId, String viagemId, String paragemId,
            String horaPartida, String horaChegada,
            Double latitude, Double longitude, String timestampRececao) {
        String agora = Instant.now().toString();
        String tsEvento = (timestampRececao != null && !timestampRececao.isBlank()) ? timestampRececao : agora;
        return new RegistoCanonico(
                idRegisto, idLote, idFonte, autoridadeId,
                "ESTATICO",
                linhaId, viagemId, paragemId, horaPartida, horaChegada,
                null, null, null,
                latitude, longitude,
                tsEvento, agora, null, "NORMALIZADO"
        );
    }

    public static RegistoCanonico criarTempoReal(
            String idRegisto, String idLote, String idFonte, String autoridadeId,
            String linhaId, String idVeiculo, Double velocidadeKmh, Integer atrasoSegundos,
            Double latitude, Double longitude, String timestampEvento) {
        String agora = Instant.now().toString();
        String tsEvento = (timestampEvento != null && !timestampEvento.isBlank()) ? timestampEvento : agora;
        return new RegistoCanonico(
                idRegisto, idLote, idFonte, autoridadeId,
                "TEMPO_REAL",
                linhaId, null, null, null, null,
                idVeiculo, velocidadeKmh, atrasoSegundos,
                latitude, longitude,
                tsEvento, agora, null, "NORMALIZADO"
        );
    }

    public RegistoCanonico marcarValido() {
        return new RegistoCanonico(
                idRegisto, idLote, idFonte, autoridadeId, tipoFluxo,
                linhaId, viagemId, paragemId, horaPartida, horaChegada,
                idVeiculo, velocidadeKmh, atrasoSegundos,
                latitude, longitude, timestampEvento, timestampNormalizacao,
                Instant.now().toString(), "VALIDO"
        );
    }
}

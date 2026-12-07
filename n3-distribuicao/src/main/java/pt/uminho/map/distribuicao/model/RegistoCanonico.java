package pt.uminho.map.distribuicao.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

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
) {}

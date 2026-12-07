package pt.uminho.map.painel.painel;

public record RegistoAceiteView(
        String idRegisto,
        String idLote,
        String autoridadeId,
        String tipoFluxo,
        String linhaId,
        String viagemOuVeiculo,
        Double latitude,
        Double longitude,
        String timestampValidacao
) {}

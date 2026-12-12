package pt.uminho.map.validacao.conversores;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;

/**
 * Conversor do Simulador (TEMPO_REAL) alinhado com simulador-eventos e Contrato v1.0.
 * Mapeia {idVeiculo, linhaId/corredor, latitude, longitude, velocidadeKmh, atrasoSegundos, timestampEvento}
 * para RegistoCanonico com tipoFluxo="TEMPO_REAL".
 */
@Component
public class ConversorSimulador implements ConversorFormato {

    private final ObjectMapper mapper;

    public ConversorSimulador(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String getFormatoSuportado() {
        return "SIMULADOR";
    }

    @Override
    public RegistoCanonico converter(RegistoBruto bruto) throws Exception {
        if (bruto.payloadBruto() == null || bruto.payloadBruto().isBlank()) {
            throw new IllegalArgumentException("Payload do simulador vazio");
        }
        JsonNode node = mapper.readTree(bruto.payloadBruto());
        if (!node.isObject()) {
            throw new IllegalArgumentException("Payload do simulador deve ser um objeto JSON");
        }

        String autoridade = bruto.autoridadeEfetiva();
        String idVeiculo = textoOuNull(node, "idVeiculo");
        String linhaId = textoOuNull(node, "linhaId");
        if (linhaId == null) {
            linhaId = textoOuNull(node, "corredor");
        }
        Double lat = doubleOuNull(node, "latitude");
        Double lon = doubleOuNull(node, "longitude");
        Double velocidade = doubleOuNull(node, "velocidadeKmh");
        Integer atraso = intOuNull(node, "atrasoSegundos");
        String tsEvento = textoOuNull(node, "timestampEvento");
        if (tsEvento == null) {
            tsEvento = bruto.timestampRececao();
        }

        return RegistoCanonico.criarTempoReal(
                bruto.idRegisto(),
                bruto.idLote(),
                bruto.idFonte(),
                autoridade,
                linhaId,
                idVeiculo,
                velocidade,
                atraso != null ? atraso : 0,
                lat,
                lon,
                tsEvento
        );
    }

    private String textoOuNull(JsonNode node, String campo) {
        return node.hasNonNull(campo) && !node.get(campo).asText().isBlank()
                ? node.get(campo).asText().trim()
                : null;
    }

    private Double doubleOuNull(JsonNode node, String campo) {
        if (!node.hasNonNull(campo)) {
            return null;
        }
        JsonNode val = node.get(campo);
        if (val.isNumber()) {
            return val.asDouble();
        }
        if (val.isTextual()) {
            String txt = val.asText().trim();
            return txt.isEmpty() ? null : Double.parseDouble(txt);
        }
        throw new IllegalArgumentException("Tipo invalido no campo numerico '" + campo + "'");
    }

    private Integer intOuNull(JsonNode node, String campo) {
        if (!node.hasNonNull(campo)) {
            return null;
        }
        JsonNode val = node.get(campo);
        if (val.isNumber()) {
            return val.asInt();
        }
        if (val.isTextual()) {
            String txt = val.asText().trim();
            return txt.isEmpty() ? null : Integer.parseInt(txt);
        }
        throw new IllegalArgumentException("Tipo invalido no campo inteiro '" + campo + "'");
    }
}

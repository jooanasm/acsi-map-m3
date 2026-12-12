package pt.uminho.map.validacao.conversores;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;

/**
 * Conversor JSON incorporado do PR #20 (T12) e adaptado ao Contrato v1.0.
 * Suporta nomes da Autoridade B (codigoLinha, codigoViagem, codigoParagem, partida, chegada, lat, lon)
 * bem como nomes canonicos diretos (linhaId, viagemId, paragemId, horaPartida, horaChegada, latitude, longitude).
 */
@Component
public class ConversorJson implements ConversorFormato {

    private final ObjectMapper mapper;

    public ConversorJson(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String getFormatoSuportado() {
        return "JSON";
    }

    @Override
    public RegistoCanonico converter(RegistoBruto bruto) throws Exception {
        if (bruto.payloadBruto() == null || bruto.payloadBruto().isBlank()) {
            throw new IllegalArgumentException("Payload JSON vazio");
        }
        JsonNode node = mapper.readTree(bruto.payloadBruto());
        if (!node.isObject()) {
            throw new IllegalArgumentException("Payload JSON individual deve ser um objeto");
        }

        String autoridade = bruto.autoridadeEfetiva();
        String linhaId = primeiroTexto(node, "codigoLinha", "linhaId");
        String viagemId = primeiroTexto(node, "codigoViagem", "viagemId");
        String paragemId = primeiroTexto(node, "codigoParagem", "paragemId");
        String horaPartida = primeiroTexto(node, "partida", "horaPartida");
        String horaChegada = primeiroTexto(node, "chegada", "horaChegada");
        Double lat = primeiroDouble(node, "lat", "latitude");
        Double lon = primeiroDouble(node, "lon", "longitude");

        return RegistoCanonico.criarEstatico(
                bruto.idRegisto(),
                bruto.idLote(),
                bruto.idFonte(),
                autoridade,
                linhaId,
                viagemId,
                paragemId,
                horaPartida,
                horaChegada,
                lat,
                lon,
                bruto.timestampRececao()
        );
    }

    private String primeiroTexto(JsonNode node, String campoA, String campoB) {
        String a = textoOuNull(node, campoA);
        return a != null ? a : textoOuNull(node, campoB);
    }

    private Double primeiroDouble(JsonNode node, String campoA, String campoB) {
        Double a = doubleOuNull(node, campoA);
        return a != null ? a : doubleOuNull(node, campoB);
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
            if (txt.isEmpty()) {
                return null;
            }
            return Double.parseDouble(txt);
        }
        throw new IllegalArgumentException("Tipo invalido no campo numerico '" + campo + "'");
    }
}

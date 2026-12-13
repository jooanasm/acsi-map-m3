package pt.uminho.map.normalizacao.conversores;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import pt.uminho.map.normalizacao.model.RegistoBruto;
import pt.uminho.map.normalizacao.model.RegistoCanonico;

import java.util.ArrayList;
import java.util.List;

@Component
public class ConversorJson implements ConversorFormato {

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String getFormatoSuportado() {
        return "JSON";
    }

    @Override
    public List<RegistoCanonico> converter(RegistoBruto bruto) throws Exception {
        JsonNode root = mapper.readTree(bruto.payloadBruto());
        List<RegistoCanonico> resultado = new ArrayList<>();

        String autoridade = root.hasNonNull("autoridade") ? root.get("autoridade").asText() : bruto.idFonte();
        String loteId = root.hasNonNull("loteId") ? root.get("loteId").asText() : bruto.idLote();

        if (root.has("registos") && root.get("registos").isArray()) {
            for (JsonNode item : root.get("registos")) {
                resultado.add(mapearItemJson(bruto.idRegisto(), loteId, autoridade, item));
            }
        } else {
            resultado.add(mapearItemJson(bruto.idRegisto(), loteId, autoridade, root));
        }
        return resultado;
    }

    private RegistoCanonico mapearItemJson(String idRegisto, String idLote, String autoridade, JsonNode node) {
        return RegistoCanonico.criar(
                idRegisto,
                idLote,
                autoridade,
                textoOuNull(node, "codigoLinha"),
                textoOuNull(node, "codigoViagem"),
                textoOuNull(node, "codigoParagem"),
                textoOuNull(node, "partida"),
                textoOuNull(node, "chegada"),
                doubleOuNull(node, "lat"),
                doubleOuNull(node, "lon")
        );
    }

    private String textoOuNull(JsonNode node, String campo) {
        return node.hasNonNull(campo) && !node.get(campo).asText().isBlank() ? node.get(campo).asText() : null;
    }

    private Double doubleOuNull(JsonNode node, String campo) {
        return node.hasNonNull(campo) && node.get(campo).isNumber() ? node.get(campo).asDouble() : null;
    }
}
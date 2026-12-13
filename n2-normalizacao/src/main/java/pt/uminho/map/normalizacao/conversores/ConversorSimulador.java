package pt.uminho.map.normalizacao.conversores;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import pt.uminho.map.normalizacao.model.RegistoBruto;
import pt.uminho.map.normalizacao.model.RegistoCanonico;

import java.util.List;

@Component
public class ConversorSimulador implements ConversorFormato {

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String getFormatoSuportado() {
        return "SIMULADOR";
    }

    @Override
    public List<RegistoCanonico> converter(RegistoBruto bruto) throws Exception {
        JsonNode node = mapper.readTree(bruto.payloadBruto());

        String autoridade = node.hasNonNull("autoridadeId") ? node.get("autoridadeId").asText() : bruto.idFonte();
        String linhaId = node.hasNonNull("linhaId") ? node.get("linhaId").asText() : null;
        String viagemId = node.hasNonNull("viagemId") ? node.get("viagemId").asText() : null;
        String paragemId = node.hasNonNull("paragemId") ? node.get("paragemId").asText() : null;
        String partida = node.hasNonNull("horaPartida") ? node.get("horaPartida").asText() : null;
        String chegada = node.hasNonNull("horaChegada") ? node.get("horaChegada").asText() : null;
        Double lat = node.hasNonNull("latitude") ? node.get("latitude").asDouble() : null;
        Double lon = node.hasNonNull("longitude") ? node.get("longitude").asDouble() : null;

        return List.of(RegistoCanonico.criar(
                bruto.idRegisto(), bruto.idLote(), autoridade,
                linhaId, viagemId, paragemId, partida, chegada, lat, lon
        ));
    }
}
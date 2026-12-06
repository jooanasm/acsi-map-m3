package pt.uminho.map.ingestao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class IngestaoController {

    private static final Set<String> FONTES_ATIVAS = Set.of(
        "AT-BRAGA", "AUT_BRAGA", "AUTORIDADE_B", "SIMULADOR"
    );

    private final ProducerTemplate producerTemplate;
    private final ObjectMapper objectMapper;

    public IngestaoController(ProducerTemplate producerTemplate, ObjectMapper objectMapper) {
        this.producerTemplate = producerTemplate;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/ingest")
    public ResponseEntity receberLote(
            @RequestHeader(value = "X-Fonte-Id", required = false) String idFonte,
            @RequestHeader(value = "X-Formato", defaultValue = "JSON") String formato,
            @RequestBody(required = false) String payload) {

        String idLote = UUID.randomUUID().toString();
        String timestamp = Instant.now().toString();

        if (idFonte == null || idFonte.isBlank() || !FONTES_ATIVAS.contains(idFonte.toUpperCase())) {
            rejeitarLote(idLote, idFonte, "Fonte desconhecida ou inativa", timestamp);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                "status", "RECUSADO",
                "idLote", idLote,
                "motivo", "Fonte desconhecida ou inativa"
            ));
        }

        if (payload == null || payload.isBlank()) {
            rejeitarLote(idLote, idFonte, "Lote vazio ou corrompido", timestamp);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "status", "RECUSADO",
                "idLote", idLote,
                "motivo", "Lote vazio ou corrompido"
            ));
        }

        List registos;
        try {
            registos = dividirLote(payload, formato.toUpperCase());
        } catch (Exception e) {
            rejeitarLote(idLote, idFonte, "Formato invalido: " + e.getMessage(), timestamp);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "status", "RECUSADO",
                "idLote", idLote,
                "motivo", "Formato invalido"
            ));
        }

        for (Object itemObj : registos) {
            String registoBruto = itemObj.toString();
            Map<String, Object> mensagem = new LinkedHashMap<>();
            mensagem.put("idRegisto", UUID.randomUUID().toString());
            mensagem.put("idLote", idLote);
            mensagem.put("idFonte", idFonte.toUpperCase());
            mensagem.put("formato", formato.toUpperCase());
            mensagem.put("timestampRececao", timestamp);
            mensagem.put("payloadBruto", registoBruto);

            try {
                String json = objectMapper.writeValueAsString(mensagem);
                producerTemplate.asyncSendBody("direct:publicar-raw", json);
            } catch (Exception ignored) {
            }
        }

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
            "status", "ACEITE",
            "idLote", idLote,
            "idFonte", idFonte.toUpperCase(),
            "totalRegistos", registos.size()
        ));
    }

    private List dividirLote(String payload, String formato) throws Exception {
        List lista = new ArrayList();
        if ("CSV".equals(formato)) {
            String[] linhas = payload.split("\\r?\\n");
            for (int i = 0; i < linhas.length; i++) {
                String linha = linhas[i].trim();
                if (linha.isEmpty()) continue;
                if (i == 0 && linha.toLowerCase().contains("id")) continue;
                lista.add(linha);
            }
        } else {
            JsonNode node = objectMapper.readTree(payload);
            if (node.isArray()) {
                for (JsonNode item : node) {
                    lista.add(objectMapper.writeValueAsString(item));
                }
            } else {
                lista.add(objectMapper.writeValueAsString(node));
            }
        }
        if (lista.isEmpty()) {
            throw new IllegalArgumentException("Nenhum registo encontrado no lote");
        }
        return lista;
    }

    private void rejeitarLote(String idLote, String idFonte, String motivo, String timestamp) {
        try {
            Map<String, Object> rejeicao = new LinkedHashMap<>();
            rejeicao.put("idRejeicao", UUID.randomUUID().toString());
            rejeicao.put("idLote", idLote);
            rejeicao.put("idFonte", idFonte != null ? idFonte : "DESCONHECIDA");
            rejeicao.put("faseFalha", "INGESTAO");
            rejeicao.put("motivoNaoTecnico", motivo);
            rejeicao.put("dataHoraRejeicao", timestamp);

            String json = objectMapper.writeValueAsString(rejeicao);
            producerTemplate.asyncSendBody("direct:publicar-rejeitado", json);
        } catch (Exception ignored) {
        }
    }
}
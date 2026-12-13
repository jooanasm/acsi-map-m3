package pt.uminho.map.exportador.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import pt.uminho.map.exportador.model.ConjuntoExportacao;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Interface de Saida NAP ({O.3.0.3.i}) - INT-03.
 * Envia o conjunto no contrato oficial do NAP simulado (JSON com conjuntoId; a deduplicacao e feita
 * no NAP por conjuntoId / Idempotency-Key). O XML NeTEx/SIRI gerado pelo Adapter segue em "payload".
 */
@Component
public class ClienteNapHttp {

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${nap.url:http://localhost:8089/api/nap/conjuntos}")
    private String napUrl;

    public void enviar(ConjuntoExportacao conjunto, String payloadXml) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Idempotency-Key", conjunto.idConjunto());

        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("conjuntoId", conjunto.idConjunto());
        corpo.put("formato", conjunto.formatoDestino().toUpperCase());
        corpo.put("autoridadeId", conjunto.autoridadeId());
        corpo.put("totalRegistos", conjunto.registos().size());
        corpo.put("payload", payloadXml);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(corpo, headers);
        ResponseEntity<String> response = restTemplate.postForEntity(napUrl, request, String.class);

        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("NAP devolveu código HTTP inesperado: " + response.getStatusCode());
        }
    }
}

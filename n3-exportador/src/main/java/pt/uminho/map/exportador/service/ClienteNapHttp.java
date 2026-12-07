package pt.uminho.map.exportador.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import pt.uminho.map.exportador.model.ConjuntoExportacao;

@Component
public class ClienteNapHttp {

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${nap.url:http://localhost:8080/api/nap/export}")
    private String napUrl;

    public void enviar(ConjuntoExportacao conjunto, String payloadXml) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_XML);
        headers.set("X-Id-Conjunto", conjunto.idConjunto());
        headers.set("X-Formato-Destino", conjunto.formatoDestino());
        headers.set("X-Autoridade-Id", conjunto.autoridadeId());

        HttpEntity<String> request = new HttpEntity<>(payloadXml, headers);
        ResponseEntity<String> response = restTemplate.postForEntity(napUrl, request, String.class);

        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("NAP devolveu código HTTP inesperado: " + response.getStatusCode());
        }
    }
}
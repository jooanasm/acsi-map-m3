package pt.uminho.map.distribuicao.exportacao;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import pt.uminho.map.distribuicao.model.ConjuntoExportacao;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Interface de Saida NAP ({O.3.0.3.i} / INT-03).
 * Envia conjuntos formatados para o NAP Simulado com conjuntoId e header Idempotency-Key.
 */
@Component
public class ClienteNapHttp {

    private final RestTemplate restTemplate;
    private final String napUrl;

    @Autowired
    public ClienteNapHttp(
            @Value("${map.nap.url:http://localhost:8089/api/nap/conjuntos}") String napUrl,
            @Value("${map.nap.connect-timeout-ms:2000}") int connectTimeoutMs,
            @Value("${map.nap.read-timeout-ms:3000}") int readTimeoutMs) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(connectTimeoutMs);
        rf.setReadTimeout(readTimeoutMs);
        this.restTemplate = new RestTemplate(rf);
        this.napUrl = napUrl;
    }

    /** Construtor para testes unitarios com RestTemplate mockado. */
    ClienteNapHttp(RestTemplate restTemplate, String napUrl) {
        this.restTemplate = restTemplate;
        this.napUrl = napUrl;
    }

    @SuppressWarnings("unchecked")
    public ResultadoEnvioNap enviarConjunto(ConjuntoExportacao conjunto) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("Idempotency-Key", conjunto.conjuntoId());

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("conjuntoId", conjunto.conjuntoId());
            body.put("autoridadeId", conjunto.autoridadeId());
            body.put("formato", conjunto.formato());
            body.put("tipoFluxo", conjunto.tipoFluxo());
            body.put("versaoSchema", conjunto.versaoSchema());
            body.put("totalRegistos", conjunto.totalRegistos());
            body.put("idsRegistos", conjunto.idsRegistos());
            body.put("payloadFormatado", conjunto.payloadFormatado());
            body.put("tentativas", conjunto.tentativas() + 1);
            body.put("timestampGeracao", conjunto.timestampGeracao());

            HttpEntity<Map<String, Object>> req = new HttpEntity<>(body, headers);
            ResponseEntity<Map> resp = restTemplate.postForEntity(napUrl, req, Map.class);

            if (resp.getStatusCode().is2xxSuccessful()) {
                Map<String, Object> respBody = resp.getBody();
                String estado = respBody != null ? String.valueOf(respBody.getOrDefault("estado", "ACEITE")) : "ACEITE";
                if ("ACEITE".equalsIgnoreCase(estado) || "DUPLICADO_IGNORADO".equalsIgnoreCase(estado)) {
                    return ResultadoEnvioNap.confirmado(estado);
                }
                return ResultadoEnvioNap.falha("Resposta inesperada do NAP: " + estado);
            }
            return ResultadoEnvioNap.falha("HTTP " + resp.getStatusCode().value());
        } catch (Exception e) {
            return ResultadoEnvioNap.falha(e.getMessage());
        }
    }

    public record ResultadoEnvioNap(boolean confirmado, String detalhe) {
        public static ResultadoEnvioNap confirmado(String estado) {
            return new ResultadoEnvioNap(true, estado);
        }

        public static ResultadoEnvioNap falha(String erro) {
            return new ResultadoEnvioNap(false, erro);
        }
    }
}

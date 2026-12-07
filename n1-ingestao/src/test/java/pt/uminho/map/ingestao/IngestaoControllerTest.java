package pt.uminho.map.ingestao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IngestaoControllerTest {

    private ProducerTemplate producerTemplate;
    private RepositorioIngestao repositorio;
    private ObjectMapper objectMapper;
    private IngestaoController controller;

    @BeforeEach
    void setup() {
        producerTemplate = mock(ProducerTemplate.class);
        repositorio = mock(RepositorioIngestao.class);
        objectMapper = new ObjectMapper();
        controller = new IngestaoController(producerTemplate, objectMapper, repositorio);
    }

    @Test
    void deveDividirArrayRegistosJsonComIdsDeterministicosUnicos() throws Exception {
        when(repositorio.procurarFonteAtiva("AT-B"))
                .thenReturn(Optional.of(new FonteConfig("AT-B", "AT-B", "ESTATICO", "JSON", true)));
        when(repositorio.loteJaAceite("LOTE-AT-B-20261202-01")).thenReturn(false);

        String jsonLote = """
                {
                  "autoridade": "AT-B",
                  "loteId": "LOTE-AT-B-20261202-01",
                  "registos": [
                    {"codigoLinha":"B10","codigoViagem":"VB-101","codigoParagem":"PB-01","partida":"07:30:00","chegada":"07:50:00","lat":41.4425,"lon":-8.2918},
                    {"codigoLinha":"B10","codigoViagem":"VB-102","codigoParagem":"PB-02","partida":"08:00:00","chegada":"08:25:00","lat":41.4480,"lon":-8.2960}
                  ]
                }
                """;

        ResponseEntity<?> resp = controller.receberLote("AT-B", "JSON", null, jsonLote);

        assertEquals(HttpStatus.ACCEPTED, resp.getStatusCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        assertNotNull(body);
        assertEquals("ACEITE", body.get("status"));
        assertEquals("LOTE-AT-B-20261202-01", body.get("idLote"));
        assertEquals(2, body.get("totalRegistos"));

        ArgumentCaptor<String> msgCaptor = ArgumentCaptor.forClass(String.class);
        verify(producerTemplate, times(2)).sendBodyAndHeader(
                eq("direct:publicar-raw"), msgCaptor.capture(), eq(KafkaConstants.KEY), eq("AT-B"));

        Set<String> ids = new HashSet<>();
        for (String msg : msgCaptor.getAllValues()) {
            JsonNode env = objectMapper.readTree(msg);
            assertEquals("AT-B", env.get("autoridadeId").asText());
            assertEquals("JSON", env.get("formato").asText());
            assertTrue(env.get("payloadBruto").isTextual());
            ids.add(env.get("idRegisto").asText());
        }
        assertEquals(2, ids.size());
        verify(repositorio).registarLoteIdempotente(
                eq("LOTE-AT-B-20261202-01"), eq("AT-B"), eq("AT-B"), eq("JSON"), eq(2), eq("ACEITE"), isNull());
    }

    @Test
    void deveDetetarLoteDuplicadoSemRepublicar() {
        when(repositorio.procurarFonteAtiva("AT-BRAGA"))
                .thenReturn(Optional.of(new FonteConfig("AT-BRAGA", "AT-BRAGA", "ESTATICO", "CSV", true)));
        when(repositorio.loteJaAceite("LOTE-DUP-01")).thenReturn(true);

        String csv = "autoridadeId,linhaId,viagemId,paragemId,horaPartida,horaChegada,latitude,longitude\n"
                + "AT-BRAGA,L01,V1001,P01,08:00:00,08:15:00,41.5454,-8.4265";

        ResponseEntity<?> resp = controller.receberLote("AT-BRAGA", "CSV", "LOTE-DUP-01", csv);

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        assertEquals("DUPLICADO", body.get("status"));
        verifyNoInteractions(producerTemplate);
    }

    @Test
    void deveDevolver403ERejeitarFonteDesconhecida() {
        when(repositorio.procurarFonteAtiva("INTRUSO")).thenReturn(Optional.empty());

        ResponseEntity<?> resp = controller.receberLote("INTRUSO", "CSV", null, "a,b,c");

        assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode());
        verify(producerTemplate, times(1)).sendBodyAndHeader(
                eq("direct:publicar-rejeitado"), contains("\"codigoRegra\":\"REC-001\""), eq(KafkaConstants.KEY), eq("DESCONHECIDA"));
    }

    @Test
    void deveDevolver503QuandoKafkaFalha() {
        when(repositorio.procurarFonteAtiva("AT-BRAGA"))
                .thenReturn(Optional.of(new FonteConfig("AT-BRAGA", "AT-BRAGA", "ESTATICO", "CSV", true)));
        when(repositorio.loteJaAceite(anyString())).thenReturn(false);
        doThrow(new RuntimeException("Kafka broker down"))
                .when(producerTemplate).sendBodyAndHeader(eq("direct:publicar-raw"), any(), anyString(), any());

        String csv = "AT-BRAGA,L01,V1001,P01,08:00:00,08:15:00,41.5454,-8.4265";
        ResponseEntity<?> resp = controller.receberLote("AT-BRAGA", "CSV", null, csv);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, resp.getStatusCode());
        verify(repositorio, never()).registarLoteIdempotente(any(), any(), any(), any(), anyInt(), eq("ACEITE"), any());
    }

    @Test
    void deveGerarIdSha256DeterministicoParaMesmoRegisto() {
        String id1 = IngestaoController.gerarIdDeterministico("AT-BRAGA", "CSV", "AT-BRAGA,L01,V1,P1,08:00:00,08:15:00,41.5,-8.4");
        String id2 = IngestaoController.gerarIdDeterministico("AT-BRAGA", "CSV", "AT-BRAGA,L01,V1,P1,08:00:00,08:15:00,41.5,-8.4");
        String id3 = IngestaoController.gerarIdDeterministico("AT-BRAGA", "CSV", "AT-BRAGA,L02,V2,P2,09:00:00,09:15:00,41.5,-8.4");

        assertEquals(id1, id2);
        assertEquals(64, id1.length());
        assertNotEquals(id1, id3);
    }
}

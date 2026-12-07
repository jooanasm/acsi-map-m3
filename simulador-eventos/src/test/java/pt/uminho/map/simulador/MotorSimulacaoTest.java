package pt.uminho.map.simulador;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MotorSimulacaoTest {

    private ProducerTemplate producerTemplate;
    private ObjectMapper objectMapper;
    private MotorSimulacao motor;

    @BeforeEach
    void setup() {
        producerTemplate = mock(ProducerTemplate.class);
        objectMapper = new ObjectMapper();
        motor = new MotorSimulacao(producerTemplate, objectMapper, 20, 5, 10, "normal", "SIMULADOR");
    }

    @Test
    void deveEmitirEnvelopeConformeContratoV1ComPayloadString() throws Exception {
        Map<String, Object> env = motor.construirEnvelope("normal", "SIMULADOR", "SIM-TEST-01");

        assertEquals("SIMULADOR", env.get("formato"));
        assertEquals("TEMPO_REAL", env.get("tipoFluxo"));
        assertEquals("SIMULADOR", env.get("autoridadeId"));
        assertInstanceOf(String.class, env.get("payloadBruto"));

        JsonNode payload = objectMapper.readTree((String) env.get("payloadBruto"));
        assertTrue(payload.get("idVeiculo").asText().startsWith("VEIC-"));
        assertNotNull(payload.get("linhaId").asText());
        assertEquals(0, payload.get("atrasoSegundos").asInt());
        assertTrue(payload.hasNonNull("latitude"));
        assertTrue(payload.hasNonNull("longitude"));
        assertTrue(payload.hasNonNull("velocidadeKmh"));
    }

    @Test
    void deveInjetarAtrasoEDadosEmFaltaConformeCenario() throws Exception {
        Map<String, Object> atraso = motor.construirEnvelope("atraso", "SIMULADOR", "SIM-TEST-02");
        JsonNode pAtraso = objectMapper.readTree((String) atraso.get("payloadBruto"));
        assertTrue(pAtraso.get("atrasoSegundos").asInt() >= 180);

        Map<String, Object> falta = motor.construirEnvelope("dados-em-falta", "SIMULADOR", "SIM-TEST-03");
        JsonNode pFalta = objectMapper.readTree((String) falta.get("payloadBruto"));
        assertFalse(pFalta.has("latitude"));
        assertTrue(pFalta.get("velocidadeKmh").isNull());
    }

    @Test
    void deveArrancarLoopContinuoEImpedirDuploArranque() throws Exception {
        assertTrue(motor.iniciar(20, 5, 50, "normal", "SIMULADOR"));
        assertFalse(motor.iniciar(20, 5, 50, "normal", "SIMULADOR"));

        Thread.sleep(250);
        Map<String, Object> estado = motor.parar();

        assertEquals(false, estado.get("emExecucao"));
        assertTrue(((Long) estado.get("eventosNaExecucao")) > 0);
        verify(producerTemplate, atLeastOnce()).sendBodyAndHeader(
                eq("direct:publicar-simulado"), any(), eq("kafka.KEY"), argThat(k -> k != null && k.toString().startsWith("VEIC-")));
    }
}

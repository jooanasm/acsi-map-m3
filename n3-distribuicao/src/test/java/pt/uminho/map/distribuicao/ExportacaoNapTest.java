package pt.uminho.map.distribuicao;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.uminho.map.distribuicao.conversores.AdaptadorNeTExMinimo;
import pt.uminho.map.distribuicao.conversores.AdaptadorSiriMinimo;
import pt.uminho.map.distribuicao.exportacao.AgregadorConjuntos;
import pt.uminho.map.distribuicao.exportacao.ClienteNapHttp;
import pt.uminho.map.distribuicao.exportacao.ExportadorNapService;
import pt.uminho.map.distribuicao.exportacao.RepositorioExportacao;
import pt.uminho.map.distribuicao.model.ConjuntoExportacao;
import pt.uminho.map.distribuicao.model.RegistoCanonico;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExportacaoNapTest {

    private RepositorioExportacao repositorioExportacao;
    private ClienteNapHttp clienteNap;
    private ProducerTemplate producerTemplate;
    private ExportadorNapService exportadorNap;
    private AgregadorConjuntos agregador;

    @BeforeEach
    void setup() {
        repositorioExportacao = mock(RepositorioExportacao.class);
        clienteNap = mock(ClienteNapHttp.class);
        producerTemplate = mock(ProducerTemplate.class);
        exportadorNap = new ExportadorNapService(repositorioExportacao, clienteNap, producerTemplate, new ObjectMapper());
        agregador = new AgregadorConjuntos(
                List.of(new AdaptadorNeTExMinimo(), new AdaptadorSiriMinimo()),
                exportadorNap,
                500,
                100
        );
    }

    @Test
    void deveAgregarEConverterEstaticoParaNeTExComConjuntoIdDeterministico() {
        String agora = Instant.now().toString();
        RegistoCanonico r1 = new RegistoCanonico(
                "id-1", "lote-1", "AT-BRAGA", "AT-BRAGA", "ESTATICO",
                "L01", "V1001", "P01", "08:00:00", "08:15:00",
                null, null, null, 41.5454, -8.4265, agora, agora, agora, "VALIDO"
        );
        RegistoCanonico rInvalido = new RegistoCanonico(
                "id-bad", "lote-1", "AT-BRAGA", "AT-BRAGA", "ESTATICO",
                "L01", "V1002", "P02", "08:00:00", "08:15:00",
                null, null, null, 41.5454, -8.4265, agora, agora, agora, "REJEITADO"
        );

        assertFalse(agregador.adicionar(rInvalido));

        Optional<ConjuntoExportacao> c1 = agregador.construirConjunto("ESTATICO", List.of(r1, rInvalido));
        Optional<ConjuntoExportacao> c2 = agregador.construirConjunto("ESTATICO", List.of(r1));

        assertTrue(c1.isPresent());
        assertTrue(c2.isPresent());
        ConjuntoExportacao conjunto = c1.get();
        assertEquals(c2.get().conjuntoId(), conjunto.conjuntoId());
        assertTrue(conjunto.conjuntoId().startsWith("NAP-NETEX-"));
        assertEquals("NETEX", conjunto.formato());
        assertEquals("AT-BRAGA", conjunto.autoridadeId());
        assertEquals(1, conjunto.totalRegistos());
        assertTrue(conjunto.payloadFormatado().contains("<PublicationDelivery"));
        assertTrue(conjunto.payloadFormatado().contains("<ScheduledStopPoint id=\"P01\">"));
        assertFalse(conjunto.payloadFormatado().contains("V1002"));
    }

    @Test
    void deveConverterTempoRealParaSiriMinimo() {
        String agora = Instant.now().toString();
        RegistoCanonico rt = new RegistoCanonico(
                "id-rt-1", "SIM-1", "SIMULADOR", "SIMULADOR", "TEMPO_REAL",
                "BRAGA-CENTRO", null, null, null, null,
                "VEIC-01", 42.5, 180, 41.5512, -8.4219, agora, agora, agora, "VALIDO"
        );

        ConjuntoExportacao conjunto = agregador.construirConjunto("TEMPO_REAL", List.of(rt)).orElseThrow();

        assertTrue(conjunto.conjuntoId().startsWith("NAP-SIRI-"));
        assertEquals("SIRI", conjunto.formato());
        assertEquals("TEMPO_REAL", conjunto.tipoFluxo());
        assertTrue(conjunto.payloadFormatado().contains("<Siri"));
        assertTrue(conjunto.payloadFormatado().contains("<VehicleRef>VEIC-01</VehicleRef>"));
        assertTrue(conjunto.payloadFormatado().contains("<DelaySeconds>180</DelaySeconds>"));
    }

    @Test
    void deveReterEmCh4QuandoNapFalhaEReenviarComMesmoConjuntoIdQuandoRecupera() throws Exception {
        String agora = Instant.now().toString();
        RegistoCanonico r1 = new RegistoCanonico(
                "id-1", "lote-1", "AT-B", "AT-B", "ESTATICO",
                "B10", "VB-101", "PB-01", "07:30:00", "07:50:00",
                null, null, null, 41.4425, -8.2918, agora, agora, agora, "VALIDO"
        );
        ConjuntoExportacao inicial = agregador.construirConjunto("ESTATICO", List.of(r1)).orElseThrow();

        // 1. NAP desligado (503)
        when(clienteNap.enviarConjunto(any())).thenReturn(ClienteNapHttp.ResultadoEnvioNap.falha("503 Service Unavailable"));
        ConjuntoExportacao retido = exportadorNap.exportar(inicial);

        assertEquals("FALHA_RETRY", retido.estadoEnvio());
        assertEquals(1, retido.tentativas());
        assertEquals(inicial.conjuntoId(), retido.conjuntoId());
        verify(producerTemplate, times(1)).sendBodyAndHeader(
                eq("direct:publicar-nap-retry"), contains(inicial.conjuntoId()), eq(KafkaConstants.KEY), eq(inicial.conjuntoId()));

        // 2. NAP volta a ficar ativo e confirma no retry com o mesmo conjuntoId
        when(repositorioExportacao.listarPendentesRetry()).thenReturn(List.of(retido));
        when(clienteNap.enviarConjunto(retido)).thenReturn(ClienteNapHttp.ResultadoEnvioNap.confirmado("ACEITE"));

        exportadorNap.processarFilaRetry();

        verify(repositorioExportacao, atLeastOnce()).guardarOuAtualizar(argThat(c ->
                c.conjuntoId().equals(inicial.conjuntoId())
                        && "CONFIRMADO".equals(c.estadoEnvio())
                        && c.tentativas() == 2));
    }
}

package pt.uminho.map.distribuicao;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import pt.uminho.map.distribuicao.consumidores.ConsumidoresController;
import pt.uminho.map.distribuicao.consumidores.RepositorioConsumidores;
import pt.uminho.map.distribuicao.exportacao.AgregadorConjuntos;
import pt.uminho.map.distribuicao.exportacao.ExportadorNapService;
import pt.uminho.map.distribuicao.exportacao.RepositorioExportacao;
import pt.uminho.map.distribuicao.model.RegistoCanonico;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConsumidoresControllerTest {

    private RepositorioConsumidores repoConsumidores;
    private ConsumidoresController controller;

    @BeforeEach
    void setup() {
        repoConsumidores = mock(RepositorioConsumidores.class);
        controller = new ConsumidoresController(
                repoConsumidores,
                mock(RepositorioExportacao.class),
                mock(AgregadorConjuntos.class),
                mock(ExportadorNapService.class)
        );
    }

    @Test
    void deveRecusarPedidoSemOuComConsumerKeyInvalida() {
        when(repoConsumidores.autenticarConsumidor(null)).thenReturn(Optional.empty());
        when(repoConsumidores.autenticarConsumidor("chave-errada")).thenReturn(Optional.empty());

        ResponseEntity<?> r1 = controller.obterDadosValidados(null, null, null, null, 50);
        ResponseEntity<?> r2 = controller.obterDadosValidados("chave-errada", null, null, null, 50);

        assertEquals(HttpStatus.UNAUTHORIZED, r1.getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, r2.getStatusCode());
        verify(repoConsumidores, never()).obterDadosValidosMaisRecentes(any(), any(), any(), anyInt());
    }

    @Test
    void deveDevolverDadosValidadosParaConsumidorAutorizado() {
        String agora = Instant.now().toString();
        RegistoCanonico rt = new RegistoCanonico(
                "id-rt-1", "SIM-1", "SIMULADOR", "SIMULADOR", "TEMPO_REAL",
                "BRAGA-CENTRO", null, null, null, null,
                "VEIC-01", 40.0, 0, 41.55, -8.42, agora, agora, agora, "VALIDO"
        );
        when(repoConsumidores.autenticarConsumidor("key-ecra-paragem-01"))
                .thenReturn(Optional.of("CONS-ECRA-PARAGEM"));
        when(repoConsumidores.obterDadosValidosMaisRecentes(null, "TEMPO_REAL", null, 50))
                .thenReturn(List.of(rt));

        ResponseEntity<?> resp = controller.obterDadosValidados("key-ecra-paragem-01", null, "TEMPO_REAL", null, 50);

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        assertNotNull(body);
        assertEquals("CONS-ECRA-PARAGEM", body.get("consumidorId"));
        assertEquals(1, body.get("total"));
    }
}

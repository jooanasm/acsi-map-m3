package pt.uminho.map.nap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Collection;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class NapControllerTest {

    private NapController controller;

    @BeforeEach
    void setup() {
        controller = new NapController();
    }

    @Test
    @SuppressWarnings("unchecked")
    void deveAceitarConjuntosNeTExESiriEListarRecebidos() {
        ResponseEntity<?> rNetex = controller.receberConjunto(Map.of(
                "conjuntoId", "NAP-NETEX-001",
                "formato", "NETEX",
                "totalRegistos", 5,
                "payloadFormatado", "<PublicationDelivery/>"
        ));
        ResponseEntity<?> rSiri = controller.receberConjunto(Map.of(
                "conjuntoId", "NAP-SIRI-001",
                "formato", "SIRI",
                "totalRegistos", 10,
                "payloadFormatado", "<Siri/>"
        ));

        assertEquals(HttpStatus.OK, rNetex.getStatusCode());
        assertEquals("ACEITE", ((Map<String, Object>) rNetex.getBody()).get("estado"));
        assertEquals(HttpStatus.OK, rSiri.getStatusCode());
        assertEquals(2, ((Map<String, Object>) rSiri.getBody()).get("totalRecebidos"));

        ResponseEntity<Collection> lista = controller.listarConjuntos();
        assertEquals(2, lista.getBody().size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deveGarantirIdempotenciaPorConjuntoIdECompatibilidadeIdConjunto() {
        controller.receberConjunto(Map.of("conjuntoId", "NAP-NETEX-DUP", "formato", "NETEX"));
        ResponseEntity<?> dup1 = controller.receberConjunto(Map.of("conjuntoId", "NAP-NETEX-DUP", "formato", "NETEX"));
        ResponseEntity<?> dup2 = controller.receberConjunto(Map.of("idConjunto", "NAP-NETEX-DUP", "formato", "NETEX"));

        Map<String, Object> body1 = (Map<String, Object>) dup1.getBody();
        Map<String, Object> body2 = (Map<String, Object>) dup2.getBody();

        assertEquals("DUPLICADO_IGNORADO", body1.get("estado"));
        assertEquals(1, body1.get("totalRecebidos"));
        assertEquals(1, body1.get("duplicadosDetetados"));
        assertEquals("DUPLICADO_IGNORADO", body2.get("estado"));
        assertEquals(1, body2.get("totalRecebidos"));
        assertEquals(2, body2.get("duplicadosDetetados"));
    }

    @Test
    void deveRecusarConjuntoSemConjuntoIdCom400() {
        ResponseEntity<?> resp = controller.receberConjunto(Map.of("formato", "NETEX"));
        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deveSimularIndisponibilidade503ERecuperarQuandoReligado() {
        ResponseEntity<?> off = controller.alterarEstado(false);
        assertEquals(false, ((Map<String, Object>) off.getBody()).get("napAtivo"));

        ResponseEntity<?> falha = controller.receberConjunto(Map.of("conjuntoId", "NAP-SIRI-RETRY"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, falha.getStatusCode());
        assertEquals(0, controller.listarConjuntos().getBody().size());

        controller.alterarEstado(true);
        ResponseEntity<?> recuperado = controller.receberConjunto(Map.of("conjuntoId", "NAP-SIRI-RETRY"));
        assertEquals(HttpStatus.OK, recuperado.getStatusCode());
        assertEquals("ACEITE", ((Map<String, Object>) recuperado.getBody()).get("estado"));
        assertEquals(1, controller.listarConjuntos().getBody().size());
    }
}

package pt.uminho.map.painel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import pt.uminho.map.painel.acessos.ControladorAcessos;
import pt.uminho.map.painel.acessos.RepositorioPerfis;
import pt.uminho.map.painel.acessos.SessaoUtilizador;
import pt.uminho.map.painel.painel.ControladorPainel;
import pt.uminho.map.painel.painel.RegistoRejeicaoView;
import pt.uminho.map.painel.painel.RepositorioPainel;
import pt.uminho.map.painel.painel.ResumoQualidade;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ControladorPainelTest {

    private ControladorAcessos acessos;
    private RepositorioPainel repositorioPainel;
    private ControladorPainel controladorPainel;

    @BeforeEach
    void setup() {
        acessos = new ControladorAcessos(new RepositorioPerfis());
        repositorioPainel = mock(RepositorioPainel.class);
        controladorPainel = new ControladorPainel(acessos, repositorioPainel);
    }

    @Test
    void deveRecusarAcessoSemAutenticacao() {
        ResponseEntity<?> resp = controladorPainel.obterResumo(null, null, null, null, null);
        assertEquals(HttpStatus.UNAUTHORIZED, resp.getStatusCode());
        verifyNoInteractions(repositorioPainel);
    }

    @Test
    void deveForcarIsolamentoTerritorialParaTecnicoDeAutoridade() {
        SessaoUtilizador braga = acessos.autenticar("braga@map.pt", "braga123").orElseThrow();
        when(repositorioPainel.obterResumo("AT-BRAGA", null, null, null))
                .thenReturn(new ResumoQualidade("AT-BRAGA", 3, 3, 50.0, 3, 0));

        // Mesmo tentando pedir autoridade=AT-B no query param, o sistema forca AT-BRAGA (RES-O02)
        ResponseEntity<?> resp = controladorPainel.obterResumo(braga.token(), "AT-B", null, null, null);

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        ResumoQualidade resumo = (ResumoQualidade) resp.getBody();
        assertNotNull(resumo);
        assertEquals("AT-BRAGA", resumo.ambitoAutoridade());
        verify(repositorioPainel).obterResumo("AT-BRAGA", null, null, null);
        verify(repositorioPainel, never()).obterResumo(eq("AT-B"), any(), any(), any());
    }

    @Test
    void deveBloquearDetalheDeRejeicaoDeOutraAutoridadeCom403() {
        SessaoUtilizador braga = acessos.autenticar("braga@map.pt", "braga123").orElseThrow();
        RegistoRejeicaoView rejAtB = new RegistoRejeicaoView(
                "rej-atb-1", "r-1", "lote-b", "AT-B", "AT-B",
                "VALIDACAO_SINTATICA", "VAL-SIN-003", "horaPartida",
                "Formato invalido", "O formato da hora e invalido.", false, "{}", "2026-12-07T15:00:00Z"
        );
        when(repositorioPainel.procurarRejeicaoPorId("rej-atb-1")).thenReturn(Optional.of(rejAtB));

        ResponseEntity<?> resp = controladorPainel.detalheRejeicao(braga.token(), "rej-atb-1");
        assertEquals(HttpStatus.FORBIDDEN, resp.getStatusCode());
    }

    @Test
    void devePermitirVisaoGlobalEFiltroPorAutoridadeAoPentagonoUrbano() {
        SessaoUtilizador pentagono = acessos.autenticar("pentagono@map.pt", "pentagono123").orElseThrow();
        when(repositorioPainel.listarRejeicoes("AT-B", "2026-12-01", "2026-12-07", "VAL-SIN-003", 100))
                .thenReturn(List.of());
        when(repositorioPainel.obterResumo(null, null, null, null))
                .thenReturn(new ResumoQualidade("GLOBAL", 37, 7, 84.09, 37, 0));

        ResponseEntity<?> rGlobal = controladorPainel.obterResumo(pentagono.token(), null, null, null, null);
        ResponseEntity<?> rFiltrado = controladorPainel.listarRejeicoes(
                pentagono.token(), "AT-B", "2026-12-01", "2026-12-07", "VAL-SIN-003", 100);

        assertEquals(HttpStatus.OK, rGlobal.getStatusCode());
        assertEquals(HttpStatus.OK, rFiltrado.getStatusCode());
        verify(repositorioPainel).listarRejeicoes("AT-B", "2026-12-01", "2026-12-07", "VAL-SIN-003", 100);
    }

    @Test
    void deveCalcularTaxaValidadeCorretamente() {
        assertEquals(100.0, ResumoQualidade.calcularTaxa(0, 0));
        assertEquals(50.0, ResumoQualidade.calcularTaxa(3, 3));
        assertEquals(84.09, ResumoQualidade.calcularTaxa(37, 7));
    }
}

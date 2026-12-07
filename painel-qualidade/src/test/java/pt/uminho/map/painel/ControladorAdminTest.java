package pt.uminho.map.painel;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import pt.uminho.map.painel.acessos.ControladorAcessos;
import pt.uminho.map.painel.acessos.RepositorioPerfis;
import pt.uminho.map.painel.acessos.SessaoUtilizador;
import pt.uminho.map.painel.admin.ControladorAdmin;
import pt.uminho.map.painel.admin.RepositorioAdmin;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ControladorAdminTest {

    private ControladorAcessos acessos;
    private RepositorioAdmin repositorioAdmin;
    private ProducerTemplate producerTemplate;
    private ControladorAdmin controladorAdmin;

    @BeforeEach
    void setup() {
        acessos = new ControladorAcessos(new RepositorioPerfis());
        repositorioAdmin = mock(RepositorioAdmin.class);
        producerTemplate = mock(ProducerTemplate.class);
        controladorAdmin = new ControladorAdmin(
                acessos, repositorioAdmin, producerTemplate, new ObjectMapper(), "http://localhost:8082"
        );
    }

    @Test
    void deveBloquearNaoAutenticadosENaoAdministradores() {
        SessaoUtilizador braga = acessos.autenticar("braga@map.pt", "braga123").orElseThrow();
        SessaoUtilizador pentagono = acessos.autenticar("pentagono@map.pt", "pentagono123").orElseThrow();

        assertEquals(HttpStatus.UNAUTHORIZED, controladorAdmin.listarFontes(null).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controladorAdmin.listarFontes(braga.token()).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, controladorAdmin.listarFontes(pentagono.token()).getStatusCode());
    }

    @Test
    void deveRegistarNovaFonteComAuditoriaEPublicacaoEmConfigUpdated() {
        SessaoUtilizador admin = acessos.autenticar("admin@map.pt", "admin123").orElseThrow();
        when(repositorioAdmin.procurarFonte("AT-GUIMARAES")).thenReturn(Optional.empty());

        ResponseEntity<?> resp = controladorAdmin.registarOuAtualizarFonte(admin.token(), Map.of(
                "idFonte", "AT-GUIMARAES",
                "autoridadeId", "AT-GUIMARAES",
                "nomeFonte", "Transportes Guimaraes CSV",
                "formatoOrigem", "CSV",
                "tipoFluxo", "ESTATICO"
        ));

        assertEquals(HttpStatus.CREATED, resp.getStatusCode());
        verify(repositorioAdmin).guardarFonte(
                eq("AT-GUIMARAES"), eq("AT-GUIMARAES"), eq("Transportes Guimaraes CSV"),
                isNull(), eq("ESTATICO"), eq(false), eq("CSV"), eq("CSV"), eq("INT-01"), eq(true)
        );
        verify(repositorioAdmin).registarAuditoria(
                eq("FONTE"), eq("AT-GUIMARAES"), eq("CRIAR"), eq(admin.nome()), isNull(), any()
        );
        verify(producerTemplate).sendBodyAndHeader(
                eq("direct:publicar-config-updated"),
                contains("\"tipoAlteracao\":\"FONTE_ATUALIZADA\""),
                eq(KafkaConstants.KEY),
                eq("AT-GUIMARAES")
        );
    }

    @Test
    void deveRecusarFormatoSemConversorSuportado() {
        SessaoUtilizador admin = acessos.autenticar("admin@map.pt", "admin123").orElseThrow();

        ResponseEntity<?> resp = controladorAdmin.registarOuAtualizarFonte(admin.token(), Map.of(
                "idFonte", "AT-X",
                "formatoOrigem", "XML_PROPRIETARIO"
        ));

        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
        verify(repositorioAdmin, never()).guardarFonte(any(), any(), any(), any(), any(), anyBoolean(), any(), any(), any(), anyBoolean());
    }

    @Test
    void deveAtualizarRegraComAuditoriaEBroadcastKafka() {
        SessaoUtilizador admin = acessos.autenticar("admin@map.pt", "admin123").orElseThrow();
        Map<String, Object> regraAntes = Map.of("codigo_regra", "VAL-SEM-003", "ativa", true);
        Map<String, Object> regraDepois = Map.of("codigo_regra", "VAL-SEM-003", "ativa", true, "parametros_json", "{\"min\":0,\"max\":120}");
        when(repositorioAdmin.procurarRegra("VAL-SEM-003"))
                .thenReturn(Optional.of(regraAntes))
                .thenReturn(Optional.of(regraDepois));

        ResponseEntity<?> resp = controladorAdmin.atualizarRegra(admin.token(), "VAL-SEM-003", Map.of(
                "ativa", true,
                "parametros", Map.of("min", 0, "max", 120)
        ));

        assertEquals(HttpStatus.OK, resp.getStatusCode());
        verify(repositorioAdmin).atualizarRegra(eq("VAL-SEM-003"), eq(true), contains("120"), isNull());
        verify(repositorioAdmin).registarAuditoria(eq("REGRA"), eq("VAL-SEM-003"), eq("ATUALIZAR"), eq(admin.nome()), eq(regraAntes), eq(regraDepois));
        verify(producerTemplate).sendBodyAndHeader(
                eq("direct:publicar-config-updated"),
                contains("\"tipoAlteracao\":\"REGRA_ATUALIZADA\""),
                eq(KafkaConstants.KEY),
                eq("VAL-SEM-003")
        );
    }

    @Test
    void deveValidarLimitesDaParametrizacaoDoSimulador() {
        SessaoUtilizador admin = acessos.autenticar("admin@map.pt", "admin123").orElseThrow();

        ResponseEntity<?> invalido = controladorAdmin.atualizarConfigSimulador(admin.token(), Map.of(
                "numVeiculos", 9999,
                "numRotas", 5,
                "frequenciaEventosSeg", 10,
                "cenarioAtivo", "normal"
        ));
        assertEquals(HttpStatus.BAD_REQUEST, invalido.getStatusCode());

        when(repositorioAdmin.obterConfigSimulador()).thenReturn(Map.of("num_veiculos", 20));
        ResponseEntity<?> valido = controladorAdmin.atualizarConfigSimulador(admin.token(), Map.of(
                "numVeiculos", 20,
                "numRotas", 5,
                "frequenciaEventosSeg", 50,
                "cenarioAtivo", "atraso"
        ));
        assertEquals(HttpStatus.OK, valido.getStatusCode());
        verify(repositorioAdmin).guardarConfigSimulador(20, 5, 50, "atraso");
        verify(repositorioAdmin).registarAuditoria(eq("SIMULADOR"), eq("DEFAULT"), eq("ATUALIZAR"), eq(admin.nome()), any(), any());
    }
}

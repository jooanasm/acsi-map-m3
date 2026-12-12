package pt.uminho.map.validacao;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.uminho.map.validacao.config.CacheConfiguracao;
import pt.uminho.map.validacao.config.MetricasPipelineN2;
import pt.uminho.map.validacao.conversores.ConversorCsv;
import pt.uminho.map.validacao.conversores.ConversorFormato;
import pt.uminho.map.validacao.conversores.ConversorJson;
import pt.uminho.map.validacao.conversores.ConversorSimulador;
import pt.uminho.map.validacao.conversores.MotorNormalizacao;
import pt.uminho.map.validacao.conversores.RegistryConversores;
import pt.uminho.map.validacao.conversores.ResultadoNormalizacao;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;
import pt.uminho.map.validacao.model.RegistoRejeitado;
import pt.uminho.map.validacao.model.ValidacaoException;
import pt.uminho.map.validacao.persistencia.GestorRejeicoes;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Testes unitarios dedicados ao Filtro 1 ({O.2.0.1.c} Motor de Normalizacao / RegistryConversores):
 * verifica uniformizacao de formatos heterogeneos para RegistoCanonico (DC4),
 * extensibilidade por configuracao sem alterar o motor (DC5 / RNF08),
 * rastreabilidade de conversor/latencia e isolamento de falhas NORM-001 e NORM-002.
 */
class MotorNormalizacaoTest {

    private ObjectMapper mapper;
    private CacheConfiguracao cache;
    private RegistryConversores registry;
    private MotorNormalizacao motor;
    private GestorRejeicoes gestorRejeicoes;

    @BeforeEach
    void setup() {
        mapper = new ObjectMapper();
        cache = CacheConfiguracao.comDefaults();
        registry = new RegistryConversores(
                List.of(new ConversorCsv(), new ConversorJson(mapper), new ConversorSimulador(mapper)),
                cache
        );
        motor = new MotorNormalizacao(registry);
        gestorRejeicoes = new GestorRejeicoes(null, cache);
    }

    @Test
    void deveUniformizarCsvEJsonHeterogeneosParaMesmoEsquemaCanonico() {
        String ts = "2026-12-12T10:00:00Z";

        // Fonte A: CSV posicional
        RegistoBruto csvBruto = new RegistoBruto(
                "id-csv", "lote-csv", "AT-BRAGA", "AT-BRAGA", "CSV", "ESTATICO", null, ts,
                "AT-BRAGA,L10,V100,P01,08:00:00,08:15:00,41.5454,-8.4265"
        );
        // Fonte B: JSON com vocabulario proprio (codigoLinha, codigoViagem, codigoParagem, partida, chegada, lat, lon)
        RegistoBruto jsonBruto = new RegistoBruto(
                "id-json", "lote-json", "AT-B", "AT-B", "JSON", "ESTATICO", null, ts,
                "{\"codigoLinha\":\"L10\",\"codigoViagem\":\"V100\",\"codigoParagem\":\"P01\",\"partida\":\"08:00:00\",\"chegada\":\"08:15:00\",\"lat\":41.5454,\"lon\":-8.4265}"
        );

        ResultadoNormalizacao resCsv = motor.normalizarComRastreio(csvBruto);
        ResultadoNormalizacao resJson = motor.normalizarComRastreio(jsonBruto);

        assertEquals("CSV", resCsv.formatoOrigem());
        assertEquals("ConversorCsv", resCsv.conversorUsado());
        assertTrue(resCsv.duracaoMs() >= 0.0);

        assertEquals("JSON", resJson.formatoOrigem());
        assertEquals("ConversorJson", resJson.conversorUsado());
        assertTrue(resJson.duracaoMs() >= 0.0);

        RegistoCanonico cCsv = resCsv.registoCanonico();
        RegistoCanonico cJson = resJson.registoCanonico();

        // Ambos convergem exatamente para os mesmos campos canonicos (DC4)
        assertEquals("ESTATICO", cCsv.tipoFluxo());
        assertEquals("ESTATICO", cJson.tipoFluxo());
        assertEquals("NORMALIZADO", cCsv.estadoValidacao());
        assertEquals("NORMALIZADO", cJson.estadoValidacao());
        assertEquals(cCsv.linhaId(), cJson.linhaId());
        assertEquals(cCsv.viagemId(), cJson.viagemId());
        assertEquals(cCsv.paragemId(), cJson.paragemId());
        assertEquals(cCsv.horaPartida(), cJson.horaPartida());
        assertEquals(cCsv.horaChegada(), cJson.horaChegada());
        assertEquals(cCsv.latitude(), cJson.latitude());
        assertEquals(cCsv.longitude(), cJson.longitude());
    }

    @Test
    void deveNormalizarEventoTempoRealDoSimuladorComCorredorAlternativo() {
        String ts = "2026-12-12T10:05:00Z";
        RegistoBruto simBruto = new RegistoBruto(
                "id-sim", "SIM-EXEC-01", "SIMULADOR", "SIMULADOR", null, "TEMPO_REAL", "atraso", ts,
                "{\"idVeiculo\":\"VEIC-07\",\"corredor\":\"GUIMARAES-EXPRESS\",\"latitude\":\"41.4425\",\"longitude\":\"-8.2918\",\"velocidadeKmh\":52.4,\"atrasoSegundos\":\"120\"}"
        );

        // Mesmo com formato=null no envelope, resolve via CacheConfiguracao (SIMULADOR -> SIMULADOR)
        ResultadoNormalizacao res = motor.normalizarComRastreio(simBruto);

        assertEquals("SIMULADOR", res.formatoOrigem());
        assertEquals("ConversorSimulador", res.conversorUsado());

        RegistoCanonico c = res.registoCanonico();
        assertEquals("TEMPO_REAL", c.tipoFluxo());
        assertEquals("VEIC-07", c.idVeiculo());
        assertEquals("GUIMARAES-EXPRESS", c.linhaId());
        assertEquals(52.4, c.velocidadeKmh());
        assertEquals(120, c.atrasoSegundos());
        assertEquals(41.4425, c.latitude());
        assertEquals(-8.2918, c.longitude());
    }

    @Test
    void deveRejeitarFormatoSemConversorComNorm001EMensagemNaoTecnica() {
        RegistoBruto xmlLegado = new RegistoBruto(
                "id-xml", "lote-xml", "AT-BRAGA", "AT-BRAGA", "XML-LEGADO", "ESTATICO", null,
                Instant.now().toString(), "<horario><linha>01</linha></horario>"
        );

        ValidacaoException ex = assertThrows(ValidacaoException.class, () -> motor.normalizarComRastreio(xmlLegado));
        assertEquals("NORMALIZACAO", ex.getFaseFalha());
        assertEquals("NORM-001", ex.getCodigoRegra());
        assertEquals("formato", ex.getCampoAfetado());

        RegistoRejeitado enriquecido = gestorRejeicoes.enriquecer(new RegistoRejeitado(
                null, "id-xml", "lote-xml", "AT-BRAGA", "AT-BRAGA",
                ex.getFaseFalha(), ex.getCodigoRegra(), ex.getCampoAfetado(),
                ex.getMessage(), null, false, xmlLegado.payloadBruto(), null
        ));
        assertEquals("O formato dos dados submetidos ainda nao possui um conversor configurado.",
                enriquecido.motivoNaoTecnico());
    }

    @Test
    void deveRejeitarCsvCorrompidoComNorm002() {
        // Caso 1: menos de 8 colunas
        RegistoBruto csvCurto = new RegistoBruto(
                "id-err-1", "lote-1", "AT-BRAGA", "AT-BRAGA", "CSV", "ESTATICO", null,
                Instant.now().toString(), "AT-BRAGA,L01,V01,COLUNAS_EM_FALTA"
        );
        ValidacaoException e1 = assertThrows(ValidacaoException.class, () -> motor.normalizarComRastreio(csvCurto));
        assertEquals("NORMALIZACAO", e1.getFaseFalha());
        assertEquals("NORM-002", e1.getCodigoRegra());

        // Caso 2: coordenada nao numerica
        RegistoBruto csvCoordTexto = new RegistoBruto(
                "id-err-2", "lote-1", "AT-BRAGA", "AT-BRAGA", "CSV", "ESTATICO", null,
                Instant.now().toString(), "AT-BRAGA,L01,V01,P01,08:00:00,08:10:00,LAT_INVALIDA,-8.42"
        );
        ValidacaoException e2 = assertThrows(ValidacaoException.class, () -> motor.normalizarComRastreio(csvCoordTexto));
        assertEquals("NORMALIZACAO", e2.getFaseFalha());
        assertEquals("NORM-002", e2.getCodigoRegra());
    }

    @Test
    void deveRejeitarJsonCorrompidoOuComCoordenadaIlegivelComNorm002() {
        // Caso 1: sintaxe JSON truncada
        RegistoBruto jsonTruncado = new RegistoBruto(
                "id-j1", "lote-j", "AT-B", "AT-B", "JSON", "ESTATICO", null,
                Instant.now().toString(), "{\"codigoLinha\":\"B10\", INVALIDO"
        );
        ValidacaoException e1 = assertThrows(ValidacaoException.class, () -> motor.normalizarComRastreio(jsonTruncado));
        assertEquals("NORMALIZACAO", e1.getFaseFalha());
        assertEquals("NORM-002", e1.getCodigoRegra());

        // Caso 2: campo numerico com string nao numerica
        RegistoBruto jsonLatTexto = new RegistoBruto(
                "id-j2", "lote-j", "AT-GUIMARAES", "AT-GUIMARAES", "JSON", "ESTATICO", null,
                Instant.now().toString(),
                "{\"codigoLinha\":\"051\",\"codigoViagem\":\"GUI-1\",\"codigoParagem\":\"P1\",\"partida\":\"07:15:00\",\"chegada\":\"07:20:00\",\"lat\":\"COORD_ILEGIVEL\",\"lon\":-8.28}"
        );
        ValidacaoException e2 = assertThrows(ValidacaoException.class, () -> motor.normalizarComRastreio(jsonLatTexto));
        assertEquals("NORMALIZACAO", e2.getFaseFalha());
        assertEquals("NORM-002", e2.getCodigoRegra());
    }

    @Test
    void deveSuportarNovoFormatoApenasPorRegistoEConfiguracaoRnf08() {
        // Simula extensao DC5 / RNF08: novo conversor PIPE_TXT (separado por ';') sem alterar MotorNormalizacao
        ConversorFormato conversorPipe = new ConversorFormato() {
            @Override
            public String getFormatoSuportado() {
                return "PIPE_TXT";
            }

            @Override
            public RegistoCanonico converter(RegistoBruto b) {
                String[] p = b.payloadBruto().split(";");
                return RegistoCanonico.criarEstatico(
                        b.idRegisto(), b.idLote(), b.idFonte(), b.autoridadeEfetiva(),
                        p[0], p[1], p[2], p[3], p[4],
                        Double.parseDouble(p[5]), Double.parseDouble(p[6]), b.timestampRececao()
                );
            }
        };

        registry.registar(conversorPipe);
        cache.registarFonteConversorEmMemoria("AT-VIANA-NOVA", "PIPE_TXT");

        RegistoBruto novoRegisto = new RegistoBruto(
                "id-viana-1", "lote-viana", "AT-VIANA-NOVA", "AT-VIANA", null, "ESTATICO", null,
                "2026-12-12T11:00:00Z", "V01;VJ-99;PV-02;09:00:00;09:18:00;41.6932;-8.8329"
        );

        ResultadoNormalizacao res = motor.normalizarComRastreio(novoRegisto);
        assertEquals("PIPE_TXT", res.formatoOrigem());
        assertEquals("V01", res.registoCanonico().linhaId());
        assertEquals("AT-VIANA", res.registoCanonico().autoridadeId());
        assertTrue(registry.listarFormatosSuportados().contains("PIPE_TXT"));
    }

    @Test
    void deveContabilizarMetricasPorFiltroEPorConversorEmN2() {
        MetricasPipelineN2 metricas = new MetricasPipelineN2();
        metricas.registarRecebidoCh1();
        metricas.registarRecebidoCh1();
        metricas.registarNormalizacaoOk("ConversorCsv", 0.4);
        metricas.registarValidacaoSintaticaOk();
        metricas.registarValidacaoSemanticaOk();
        metricas.registarPublicadoCh2(1.2);
        metricas.registarFalhaFase("NORMALIZACAO");

        Map<String, Object> snap = metricas.snapshot();
        assertEquals(2L, snap.get("pipe1RecebidosCh1"));
        assertEquals(1L, snap.get("filter1NormalizadosOk"));
        assertEquals(1L, snap.get("filter1FalhasNormalizacao"));
        assertEquals(1L, snap.get("pipe4PublicadosCh2"));
        assertEquals(1L, snap.get("deadLetterEncaminhadosCh3"));
        @SuppressWarnings("unchecked")
        Map<String, Long> porConv = (Map<String, Long>) snap.get("filter1PorConversor");
        assertEquals(1L, porConv.get("ConversorCsv"));
    }
}

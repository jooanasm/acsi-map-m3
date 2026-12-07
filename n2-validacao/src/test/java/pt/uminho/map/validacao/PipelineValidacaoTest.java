package pt.uminho.map.validacao;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.uminho.map.validacao.config.CacheConfiguracao;
import pt.uminho.map.validacao.conversores.ConversorCsv;
import pt.uminho.map.validacao.conversores.ConversorJson;
import pt.uminho.map.validacao.conversores.ConversorSimulador;
import pt.uminho.map.validacao.conversores.MotorNormalizacao;
import pt.uminho.map.validacao.conversores.RegistryConversores;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;
import pt.uminho.map.validacao.model.RegistoRejeitado;
import pt.uminho.map.validacao.model.ValidacaoException;
import pt.uminho.map.validacao.persistencia.GestorRejeicoes;
import pt.uminho.map.validacao.validacao.MotorValidacaoSemantica;
import pt.uminho.map.validacao.validacao.MotorValidacaoSintatica;
import pt.uminho.map.validacao.validacao.RegraValidacaoStrategy;
import pt.uminho.map.validacao.validacao.RegrasSemanticasConfig;
import pt.uminho.map.validacao.validacao.RegrasSintaticasConfig;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PipelineValidacaoTest {

    private CacheConfiguracao cache;
    private MotorNormalizacao normalizacao;
    private MotorValidacaoSintatica sintatica;
    private MotorValidacaoSemantica semantica;
    private GestorRejeicoes gestorRejeicoes;

    @BeforeEach
    void setup() {
        ObjectMapper mapper = new ObjectMapper();
        cache = CacheConfiguracao.comDefaults();

        RegistryConversores registry = new RegistryConversores(
                List.of(new ConversorCsv(), new ConversorJson(mapper), new ConversorSimulador(mapper)),
                cache
        );
        normalizacao = new MotorNormalizacao(registry);

        RegrasSintaticasConfig sinCfg = new RegrasSintaticasConfig();
        RegrasSemanticasConfig semCfg = new RegrasSemanticasConfig();
        List<RegraValidacaoStrategy> estrategias = List.of(
                sinCfg.regraLinhaObrigatoria(),
                sinCfg.regraViagemParagemObrigatorias(),
                sinCfg.regraFormatoHoras(mapper),
                sinCfg.regraCoordenadasObrigatorias(),
                sinCfg.regraVeiculoVelocidadeObrigatorios(),
                semCfg.regraCoerenciaHorarios(),
                semCfg.regraBoundingBoxGeografico(mapper),
                semCfg.regraVelocidadePlausivel(mapper),
                semCfg.regraCoerenciaTimestampEvento(mapper)
        );
        sintatica = new MotorValidacaoSintatica(estrategias, cache);
        semantica = new MotorValidacaoSemantica(estrategias, cache);
        gestorRejeicoes = new GestorRejeicoes(null, cache);
    }

    private RegistoCanonico executarFiltros(RegistoBruto bruto) {
        RegistoCanonico c1 = normalizacao.normalizar(bruto);
        RegistoCanonico c2 = sintatica.validar(c1);
        return semantica.validar(c2);
    }

    @Test
    void deveAprovarRegistoCsvValidoDeBraga() {
        RegistoBruto bruto = new RegistoBruto(
                "r-csv-1", "lote-1", "AT-BRAGA", "AT-BRAGA", "CSV", "ESTATICO", null,
                Instant.now().toString(),
                "AT-BRAGA,L01,V1001,P01,08:00:00,08:15:00,41.5454,-8.4265"
        );
        RegistoCanonico valido = executarFiltros(bruto);

        assertEquals("VALIDO", valido.estadoValidacao());
        assertEquals("ESTATICO", valido.tipoFluxo());
        assertEquals("AT-BRAGA", valido.autoridadeId());
        assertEquals("L01", valido.linhaId());
        assertNotNull(valido.timestampValidacao());
    }

    @Test
    void deveRejeitarErrosSintaticosESemanticosDosDadosTesteCsv() {
        // Linha sem linhaId -> VAL-SIN-001
        RegistoBruto semLinha = new RegistoBruto(
                "r-csv-4", "lote-1", "AT-BRAGA", "AT-BRAGA", "CSV", "ESTATICO", null,
                Instant.now().toString(),
                "AT-BRAGA,,V3001,P08,10:00:00,10:25:00,41.5410,-8.4290"
        );
        ValidacaoException e1 = assertThrows(ValidacaoException.class, () -> executarFiltros(semLinha));
        assertEquals("VAL-SIN-001", e1.getCodigoRegra());

        // Hora chegada < partida -> VAL-SEM-001
        RegistoBruto horaInv = new RegistoBruto(
                "r-csv-5", "lote-1", "AT-BRAGA", "AT-BRAGA", "CSV", "ESTATICO", null,
                Instant.now().toString(),
                "AT-BRAGA,L03,V3002,P09,11:30:00,11:15:00,41.5480,-8.4180"
        );
        ValidacaoException e2 = assertThrows(ValidacaoException.class, () -> executarFiltros(horaInv));
        assertEquals("VAL-SEM-001", e2.getCodigoRegra());

        // Latitude 99.9999 -> VAL-SEM-002
        RegistoBruto coordInv = new RegistoBruto(
                "r-csv-6", "lote-1", "AT-BRAGA", "AT-BRAGA", "CSV", "ESTATICO", null,
                Instant.now().toString(),
                "AT-BRAGA,L03,V3003,P10,12:00:00,12:20:00,99.9999,-8.4150"
        );
        ValidacaoException e3 = assertThrows(ValidacaoException.class, () -> executarFiltros(coordInv));
        assertEquals("VAL-SEM-002", e3.getCodigoRegra());
    }

    @Test
    void deveValidarERejeitarDadosTesteJsonAutoridadeB() {
        RegistoBruto validoJson = new RegistoBruto(
                "r-json-1", "LOTE-AT-B", "AT-B", "AT-B", "JSON", "ESTATICO", null,
                Instant.now().toString(),
                "{\"codigoLinha\":\"B10\",\"codigoViagem\":\"VB-101\",\"codigoParagem\":\"PB-01\",\"partida\":\"07:30:00\",\"chegada\":\"07:50:00\",\"lat\":41.4425,\"lon\":-8.2918}"
        );
        RegistoCanonico ok = executarFiltros(validoJson);
        assertEquals("VALIDO", ok.estadoValidacao());
        assertEquals("B10", ok.linhaId());

        // Hora invalida 25:99:00 -> VAL-SIN-003
        RegistoBruto horaMalformada = new RegistoBruto(
                "r-json-3", "LOTE-AT-B", "AT-B", "AT-B", "JSON", "ESTATICO", null,
                Instant.now().toString(),
                "{\"codigoLinha\":\"B12\",\"codigoViagem\":\"VB-201\",\"codigoParagem\":\"PB-04\",\"partida\":\"25:99:00\",\"chegada\":\"09:10:00\",\"lat\":41.4510,\"lon\":-8.3010}"
        );
        ValidacaoException e = assertThrows(ValidacaoException.class, () -> executarFiltros(horaMalformada));
        assertEquals("VAL-SIN-003", e.getCodigoRegra());
    }

    @Test
    void deveValidarERejeitarEventosTempoRealDoSimulador() {
        String agora = Instant.now().toString();
        RegistoBruto simOk = new RegistoBruto(
                "r-sim-1", "SIM-1", "SIMULADOR", "SIMULADOR", "SIMULADOR", "TEMPO_REAL", "atraso",
                agora,
                "{\"idVeiculo\":\"VEIC-01\",\"linhaId\":\"BRAGA-CENTRO\",\"latitude\":41.55,\"longitude\":-8.42,\"velocidadeKmh\":45.0,\"atrasoSegundos\":180,\"timestampEvento\":\"" + agora + "\"}"
        );
        RegistoCanonico ok = executarFiltros(simOk);
        assertEquals("VALIDO", ok.estadoValidacao());
        assertEquals("TEMPO_REAL", ok.tipoFluxo());
        assertEquals("VEIC-01", ok.idVeiculo());
        assertEquals(180, ok.atrasoSegundos());

        // Cenario dados-em-falta -> VAL-SIN-004
        RegistoBruto simFalta = new RegistoBruto(
                "r-sim-2", "SIM-1", "SIMULADOR", "SIMULADOR", "SIMULADOR", "TEMPO_REAL", "dados-em-falta",
                agora,
                "{\"idVeiculo\":\"VEIC-02\",\"linhaId\":\"BRAGA-CENTRO\",\"longitude\":-8.42,\"velocidadeKmh\":null,\"atrasoSegundos\":0,\"timestampEvento\":\"" + agora + "\"}"
        );
        ValidacaoException e = assertThrows(ValidacaoException.class, () -> executarFiltros(simFalta));
        assertEquals("VAL-SIN-004", e.getCodigoRegra());
    }

    @Test
    void deveTraduzirCodigoRegraParaLinguagemNaoTecnica() {
        RegistoRejeitado raw = new RegistoRejeitado(
                "rej-1", "r-1", "l-1", "AT-BRAGA", "AT-BRAGA",
                "VALIDACAO_SEMANTICA", "VAL-SEM-001", "horaChegada",
                "horaChegada < horaPartida", null, false, "csv", Instant.now().toString()
        );
        RegistoRejeitado enriquecido = gestorRejeicoes.enriquecer(raw);
        assertEquals("A hora de chegada indicada e anterior ou igual a hora de partida.", enriquecido.motivoNaoTecnico());
        assertFalse(enriquecido.origemDesconhecida());
    }
}

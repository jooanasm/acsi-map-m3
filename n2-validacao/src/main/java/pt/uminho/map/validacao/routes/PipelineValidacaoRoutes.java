package pt.uminho.map.validacao.routes;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.uminho.map.validacao.config.CacheConfiguracao;
import pt.uminho.map.validacao.config.MetricasPipelineN2;
import pt.uminho.map.validacao.conversores.MotorNormalizacao;
import pt.uminho.map.validacao.conversores.ResultadoNormalizacao;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;
import pt.uminho.map.validacao.model.RegistoRejeitado;
import pt.uminho.map.validacao.model.ValidacaoException;
import pt.uminho.map.validacao.persistencia.GestorRejeicoes;
import pt.uminho.map.validacao.persistencia.RepositorioRegistosValidos;
import pt.uminho.map.validacao.validacao.MotorValidacaoSemantica;
import pt.uminho.map.validacao.validacao.MotorValidacaoSintatica;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Pipeline Apache Camel Pipes and Filters no no N2 (M2 Sec. 3.8.1 e 4.2):
 *  - Pipe 1 (CH1): kafka:map.ingest.raw
 *  - Filter 1: direct:normalizar ({O.2.0.1.c})
 *  - Pipe 2:   direct:validar-sintaxe
 *  - Filter 2: {O.2.0.2.c}
 *  - Pipe 3:   direct:validar-semantica
 *  - Filter 3: {O.2.0.3.c}
 *  - Data Sink + Pipe 4 (CH2): registos_validos ({O.2.0.4.d}) + kafka:map.validated.canonical
 *  - Dead-Letter Channel (CH3): kafka:map.rejected -> {O.2.1.1.c} -> registos_rejeitados ({O.2.1.2.d})
 *  - Refresh de configuracao (DC6 / RA3): kafka:map.config.updated com groupId unico por replica
 */
@Component
public class PipelineValidacaoRoutes extends RouteBuilder {

    private static final String PROP_BRUTO = "mapRegistoBruto";
    private static final String PROP_RAW_BODY = "mapRawBody";
    private static final String PROP_RASTREIO_NORM = "mapResultadoNormalizacao";
    private static final String PROP_T0_PIPELINE_NS = "mapT0PipelineNs";
    private static final String HDR_FORMATO_ORIGEM = "X-Formato-Origem";
    private static final String HDR_CONVERSOR_USADO = "X-Conversor-Usado";

    private final ObjectMapper objectMapper;
    private final MotorNormalizacao motorNormalizacao;
    private final MotorValidacaoSintatica motorValidacaoSintatica;
    private final MotorValidacaoSemantica motorValidacaoSemantica;
    private final RepositorioRegistosValidos repositorioValidos;
    private final GestorRejeicoes gestorRejeicoes;
    private final CacheConfiguracao cacheConfiguracao;
    private final MetricasPipelineN2 metricas;

    @Value("${map.topics.ingest-raw:map.ingest.raw}")
    private String topicoRaw;

    @Value("${map.topics.validated-canonical:map.validated.canonical}")
    private String topicoValidated;

    @Value("${map.topics.rejected:map.rejected}")
    private String topicoRejected;

    @Value("${map.topics.config-updated:map.config.updated}")
    private String topicoConfigUpdated;

    @Value("${map.kafka.listeners-enabled:true}")
    private boolean listenersEnabled;

    public PipelineValidacaoRoutes(
            ObjectMapper objectMapper,
            MotorNormalizacao motorNormalizacao,
            MotorValidacaoSintatica motorValidacaoSintatica,
            MotorValidacaoSemantica motorValidacaoSemantica,
            RepositorioRegistosValidos repositorioValidos,
            GestorRejeicoes gestorRejeicoes,
            CacheConfiguracao cacheConfiguracao,
            MetricasPipelineN2 metricas) {
        this.objectMapper = objectMapper;
        this.motorNormalizacao = motorNormalizacao;
        this.motorValidacaoSintatica = motorValidacaoSintatica;
        this.motorValidacaoSemantica = motorValidacaoSemantica;
        this.repositorioValidos = repositorioValidos;
        this.gestorRejeicoes = gestorRejeicoes;
        this.cacheConfiguracao = cacheConfiguracao;
        this.metricas = metricas;
    }

    @Override
    public void configure() {
        // Dead-Letter Channel (DC7 / RNF03): um registo invalido nunca bloqueia os restantes
        onException(ValidacaoException.class)
                .handled(true)
                .process(this::construirMensagemRejeicao)
                .to("direct:publicar-rejeitado");

        onException(Exception.class)
                .handled(true)
                .process(this::construirMensagemErroGenerico)
                .to("direct:publicar-rejeitado");

        // Rota central do pipeline (acionavel por Kafka em producao ou por direct:processar-bruto em testes)
        if (listenersEnabled) {
            from("kafka:" + topicoRaw + "?groupId=n2-validacao-pipeline")
                    .routeId("n2-kafka-ingest-consumer")
                    .to("direct:processar-bruto");
        }

        from("direct:processar-bruto")
                .routeId("n2-pipeline-orquestracao")
                .process(exchange -> {
                    exchange.setProperty(PROP_T0_PIPELINE_NS, System.nanoTime());
                    metricas.registarRecebidoCh1();
                    String rawJson = exchange.getIn().getBody(String.class);
                    exchange.setProperty(PROP_RAW_BODY, rawJson);
                    RegistoBruto bruto = objectMapper.readValue(rawJson, RegistoBruto.class);
                    exchange.setProperty(PROP_BRUTO, bruto);
                    exchange.getIn().setBody(bruto);
                })
                .to("direct:normalizar")
                .to("direct:validar-sintaxe")
                .to("direct:validar-semantica")
                .to("direct:persistir-e-publicar");

        // Filter 1 ({O.2.0.1.c}) - Normalizacao Canonica
        from("direct:normalizar")
                .routeId("n2-filter1-normalizar")
                .process(exchange -> {
                    RegistoBruto bruto = exchange.getIn().getBody(RegistoBruto.class);
                    ResultadoNormalizacao res = motorNormalizacao.normalizarComRastreio(bruto);
                    exchange.setProperty(PROP_RASTREIO_NORM, res);
                    metricas.registarNormalizacaoOk(res.conversorUsado(), res.duracaoMs());
                    exchange.getIn().setBody(res.registoCanonico());
                });

        // Filter 2 ({O.2.0.2.c}) - Validacao Sintatica
        from("direct:validar-sintaxe")
                .routeId("n2-filter2-validacao-sintatica")
                .process(exchange -> {
                    RegistoCanonico canonico = exchange.getIn().getBody(RegistoCanonico.class);
                    RegistoCanonico ok = motorValidacaoSintatica.validar(canonico);
                    metricas.registarValidacaoSintaticaOk();
                    exchange.getIn().setBody(ok);
                });

        // Filter 3 ({O.2.0.3.c}) - Validacao Semantica
        from("direct:validar-semantica")
                .routeId("n2-filter3-validacao-semantica")
                .process(exchange -> {
                    RegistoCanonico canonico = exchange.getIn().getBody(RegistoCanonico.class);
                    RegistoCanonico ok = motorValidacaoSemantica.validar(canonico);
                    metricas.registarValidacaoSemanticaOk();
                    exchange.getIn().setBody(ok);
                });

        // Data Sink ({O.2.0.4.d}) + Pipe 4 (CH2: map.validated.canonical)
        from("direct:persistir-e-publicar")
                .routeId("n2-sink-validos-ch2")
                .process(exchange -> {
                    RegistoCanonico valido = exchange.getIn().getBody(RegistoCanonico.class);
                    RegistoBruto bruto = exchange.getProperty(PROP_BRUTO, RegistoBruto.class);
                    ResultadoNormalizacao norm = exchange.getProperty(PROP_RASTREIO_NORM, ResultadoNormalizacao.class);
                    Long t0Ns = exchange.getProperty(PROP_T0_PIPELINE_NS, Long.class);
                    double durPipelineMs = t0Ns != null
                            ? Math.round(((System.nanoTime() - t0Ns) / 1_000_000.0) * 1000.0) / 1000.0
                            : 0.0;

                    String payloadOrig = bruto != null ? bruto.payloadBruto() : null;
                    String formatoOrig = norm != null ? norm.formatoOrigem() : (bruto != null ? bruto.formato() : null);
                    String conversor = norm != null ? norm.conversorUsado() : null;
                    Double durNormMs = norm != null ? norm.duracaoMs() : null;

                    repositorioValidos.guardarIdempotente(
                            valido, payloadOrig, formatoOrig, conversor, durNormMs, durPipelineMs
                    );
                    metricas.registarPublicadoCh2(durPipelineMs);

                    exchange.getIn().setHeader(KafkaConstants.KEY, valido.autoridadeId());
                    exchange.getIn().setBody(objectMapper.writeValueAsString(valido));
                })
                .to("direct:publicar-validado");

        from("direct:publicar-validado")
                .routeId("n2-publicar-ch2")
                .to("kafka:" + topicoValidated)
                .log("[N2-VALIDACAO] Registo valido publicado em " + topicoValidated);

        from("direct:publicar-rejeitado")
                .routeId("n2-publicar-ch3")
                .to("kafka:" + topicoRejected)
                .log("[N2-VALIDACAO] Registo rejeitado encaminhado para " + topicoRejected);

        // Consumidor CH3 ({O.2.1.1.c} Gestor de Rejeicoes -> {O.2.1.2.d} registos_rejeitados)
        if (listenersEnabled) {
            from("kafka:" + topicoRejected + "?groupId=n2-gestor-rejeicoes")
                    .routeId("n2-kafka-rejected-consumer")
                    .to("direct:consumir-rejeicao");

            // Broadcast por replica (RA3 / DC6): groupId unico garante refresh em todas as replicas N2
            String replicaGroup = "n2-config-" + UUID.randomUUID().toString().substring(0, 8);
            from("kafka:" + topicoConfigUpdated + "?groupId=" + replicaGroup)
                    .routeId("n2-kafka-config-refresh")
                    .log("[N2-VALIDACAO] Evento recebido em " + topicoConfigUpdated + " -> a recarregar regras/fontes")
                    .process(exchange -> cacheConfiguracao.recarregar());
        }

        from("direct:consumir-rejeicao")
                .routeId("n2-gestor-rejeicoes-persistir")
                .process(exchange -> {
                    String json = exchange.getIn().getBody(String.class);
                    String formatoOrig = exchange.getIn().getHeader(HDR_FORMATO_ORIGEM, String.class);
                    String conversor = exchange.getIn().getHeader(HDR_CONVERSOR_USADO, String.class);
                    RegistoRejeitado rej = objectMapper.readValue(json, RegistoRejeitado.class);
                    gestorRejeicoes.processarEGuardar(rej, formatoOrig, conversor);
                });
    }

    private void construirMensagemRejeicao(Exchange exchange) throws Exception {
        ValidacaoException ve = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, ValidacaoException.class);
        RegistoBruto bruto = exchange.getProperty(PROP_BRUTO, RegistoBruto.class);
        ResultadoNormalizacao norm = exchange.getProperty(PROP_RASTREIO_NORM, ResultadoNormalizacao.class);
        String rawBody = exchange.getProperty(PROP_RAW_BODY, String.class);

        metricas.registarFalhaFase(ve.getFaseFalha());

        String autoridade = bruto != null ? bruto.autoridadeEfetiva() : "DESCONHECIDA";
        String idRegisto = bruto != null ? bruto.idRegisto() : null;
        String idLote = bruto != null && bruto.idLote() != null ? bruto.idLote() : "LOTE-DESCONHECIDO";
        String idFonte = bruto != null && bruto.idFonte() != null ? bruto.idFonte() : "DESCONHECIDA";
        String payloadOrig = bruto != null ? bruto.payloadBruto() : rawBody;
        String formatoOrig = norm != null ? norm.formatoOrigem() : (bruto != null ? bruto.formato() : null);
        String conversor = norm != null ? norm.conversorUsado() : null;

        String idRejeicao = gerarIdRejeicaoDeterministico(idRegisto, idLote, ve.getCodigoRegra());
        String motivoClaro = cacheConfiguracao.traduzirMotivoNaoTecnico(ve.getCodigoRegra(), ve.getMessage());

        RegistoRejeitado rejeitado = new RegistoRejeitado(
                idRejeicao,
                idRegisto,
                idLote,
                idFonte,
                autoridade,
                ve.getFaseFalha(),
                ve.getCodigoRegra(),
                ve.getCampoAfetado(),
                ve.getMessage(),
                motivoClaro,
                "DESCONHECIDA".equalsIgnoreCase(autoridade),
                payloadOrig,
                Instant.now().toString()
        );

        exchange.getIn().setHeader(KafkaConstants.KEY, autoridade);
        if (formatoOrig != null) {
            exchange.getIn().setHeader(HDR_FORMATO_ORIGEM, formatoOrig);
        }
        if (conversor != null) {
            exchange.getIn().setHeader(HDR_CONVERSOR_USADO, conversor);
        }
        exchange.getIn().setBody(objectMapper.writeValueAsString(rejeitado));
    }

    private void construirMensagemErroGenerico(Exchange exchange) throws Exception {
        Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
        RegistoBruto bruto = exchange.getProperty(PROP_BRUTO, RegistoBruto.class);
        String rawBody = exchange.getProperty(PROP_RAW_BODY, String.class);

        metricas.registarFalhaFase("NORMALIZACAO");

        String autoridade = bruto != null ? bruto.autoridadeEfetiva() : "DESCONHECIDA";
        String idRegisto = bruto != null ? bruto.idRegisto() : null;
        String idLote = bruto != null && bruto.idLote() != null ? bruto.idLote() : "LOTE-DESCONHECIDO";
        String idFonte = bruto != null && bruto.idFonte() != null ? bruto.idFonte() : "DESCONHECIDA";
        String formatoOrig = bruto != null ? bruto.formato() : null;

        String motivoTec = ex != null ? ex.getMessage() : "Erro inesperado no processamento";
        String motivoClaro = cacheConfiguracao.traduzirMotivoNaoTecnico("NORM-002", null);

        RegistoRejeitado rejeitado = new RegistoRejeitado(
                gerarIdRejeicaoDeterministico(idRegisto, idLote, "NORM-002"),
                idRegisto,
                idLote,
                idFonte,
                autoridade,
                "NORMALIZACAO",
                "NORM-002",
                "payloadBruto",
                motivoTec,
                motivoClaro,
                "DESCONHECIDA".equalsIgnoreCase(autoridade),
                bruto != null ? bruto.payloadBruto() : rawBody,
                Instant.now().toString()
        );

        exchange.getIn().setHeader(KafkaConstants.KEY, autoridade);
        if (formatoOrig != null) {
            exchange.getIn().setHeader(HDR_FORMATO_ORIGEM, formatoOrig);
        }
        exchange.getIn().setBody(objectMapper.writeValueAsString(rejeitado));
    }

    private String gerarIdRejeicaoDeterministico(String idRegisto, String idLote, String codigoRegra) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String base = (idRegisto != null ? idRegisto : UUID.randomUUID().toString())
                    + "|" + idLote + "|" + codigoRegra;
            return HexFormat.of().formatHex(md.digest(base.getBytes(StandardCharsets.UTF_8))).substring(0, 32);
        } catch (Exception e) {
            return UUID.randomUUID().toString();
        }
    }
}

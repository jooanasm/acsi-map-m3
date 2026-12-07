package pt.uminho.map.distribuicao.routes;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.builder.RouteBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pt.uminho.map.distribuicao.consumidores.RepositorioConsumidores;
import pt.uminho.map.distribuicao.exportacao.AgregadorConjuntos;
import pt.uminho.map.distribuicao.exportacao.RepositorioExportacao;
import pt.uminho.map.distribuicao.model.ConjuntoExportacao;
import pt.uminho.map.distribuicao.model.RegistoCanonico;

/**
 * Rotas Apache Camel do no N3 (P3 - Distribuicao e Integracao):
 *  - Consome CH2 (map.validated.canonical) para alimentacao concorrente do Exportador NAP ({O.3.0.1.c})
 *    e do Distribuidor de Dados ({O.3.1.1.c} / INT-04);
 *  - Publica e consome CH4 (map.export.nap.retry) sincronizando a fila persistente {O.3.0.4.d}.
 */
@Component
public class DistribuicaoRoutes extends RouteBuilder {

    private static final Logger log = LoggerFactory.getLogger(DistribuicaoRoutes.class);

    private final ObjectMapper objectMapper;
    private final AgregadorConjuntos agregadorConjuntos;
    private final RepositorioConsumidores repositorioConsumidores;
    private final RepositorioExportacao repositorioExportacao;

    @Value("${map.topics.validated-canonical:map.validated.canonical}")
    private String topicoValidated;

    @Value("${map.topics.export-nap-retry:map.export.nap.retry}")
    private String topicoRetry;

    @Value("${map.kafka.listeners-enabled:true}")
    private boolean listenersEnabled;

    public DistribuicaoRoutes(
            ObjectMapper objectMapper,
            AgregadorConjuntos agregadorConjuntos,
            RepositorioConsumidores repositorioConsumidores,
            RepositorioExportacao repositorioExportacao) {
        this.objectMapper = objectMapper;
        this.agregadorConjuntos = agregadorConjuntos;
        this.repositorioConsumidores = repositorioConsumidores;
        this.repositorioExportacao = repositorioExportacao;
    }

    @Override
    public void configure() {
        if (listenersEnabled) {
            from("kafka:" + topicoValidated + "?groupId=n3-distribuicao-ch2")
                    .routeId("n3-kafka-ch2-consumer")
                    .to("direct:processar-validado");

            from("kafka:" + topicoRetry + "?groupId=n3-distribuicao-ch4-retry")
                    .routeId("n3-kafka-ch4-retry-consumer")
                    .process(exchange -> {
                        String json = exchange.getIn().getBody(String.class);
                        ConjuntoExportacao conjunto = objectMapper.readValue(json, ConjuntoExportacao.class);
                        repositorioExportacao.guardarOuAtualizar(conjunto);
                        log.info("[N3-CH4] Conjunto {} registado/atualizado na fila persistente (estado={}, tentativas={})",
                                conjunto.conjuntoId(), conjunto.estadoEnvio(), conjunto.tentativas());
                    });
        }

        from("direct:processar-validado")
                .routeId("n3-processar-validado")
                .process(exchange -> {
                    String json = exchange.getIn().getBody(String.class);
                    RegistoCanonico registo = objectMapper.readValue(json, RegistoCanonico.class);
                    agregadorConjuntos.adicionar(registo);
                    repositorioConsumidores.registarRecenteEmMemoria(registo);
                });

        from("direct:publicar-nap-retry")
                .routeId("n3-publicar-ch4-retry")
                .to("kafka:" + topicoRetry)
                .log("[N3-EXPORTADOR] Conjunto encaminhado para " + topicoRetry);
    }
}

package pt.uminho.map.ingestao;

import org.apache.camel.builder.RouteBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.stereotype.Component;

@SpringBootApplication
public class IngestaoApplication {

    public static void main(String[] args) {
        SpringApplication.run(IngestaoApplication.class, args);
    }

    @Component
    public static class IngestaoKafkaRoutes extends RouteBuilder {

        private final RepositorioIngestao repositorioIngestao;

        @Value("${map.topics.ingest-raw:map.ingest.raw}")
        private String topicoRaw;

        @Value("${map.topics.rejected:map.rejected}")
        private String topicoRejected;

        @Value("${map.topics.config-updated:map.config.updated}")
        private String topicoConfigUpdated;

        @Value("${map.kafka.config-listener-enabled:true}")
        private boolean configListenerEnabled;

        public IngestaoKafkaRoutes(RepositorioIngestao repositorioIngestao) {
            this.repositorioIngestao = repositorioIngestao;
        }

        @Override
        public void configure() {
            from("direct:publicar-raw")
                    .routeId("uc-1-0-publicar-raw")
                    .to("kafka:" + topicoRaw)
                    .log("[N1-INGESTAO] Registo publicado em " + topicoRaw);

            from("direct:publicar-rejeitado")
                    .routeId("uc-1-0-publicar-rejeitado")
                    .to("kafka:" + topicoRejected)
                    .log("[N1-INGESTAO] Lote rejeitado publicado em " + topicoRejected);

            if (configListenerEnabled) {
                from("kafka:" + topicoConfigUpdated + "?groupId=n1-ingestao-config")
                        .routeId("uc-5-0-refresh-fontes-n1")
                        .log("[N1-INGESTAO] Evento de configuracao recebido em " + topicoConfigUpdated + " -> a recarregar fontes")
                        .process(exchange -> repositorioIngestao.carregarCacheFontes());
            }
        }
    }
}

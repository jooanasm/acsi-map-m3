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

        @Value("${map.topics.ingest-raw:map.ingest.raw}")
        private String topicoRaw;

        @Value("${map.topics.rejected:map.rejected}")
        private String topicoRejected;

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
        }
    }
}
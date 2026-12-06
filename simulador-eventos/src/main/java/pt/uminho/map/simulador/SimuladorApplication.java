package pt.uminho.map.simulador;

import org.apache.camel.builder.RouteBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.stereotype.Component;

@SpringBootApplication
public class SimuladorApplication {

    public static void main(String[] args) {
        SpringApplication.run(SimuladorApplication.class, args);
    }

    @Component
    public static class SimuladorKafkaRoutes extends RouteBuilder {

        @Value("${map.topics.ingest-raw:map.ingest.raw}")
        private String topicoRaw;

        @Override
        public void configure() {
            from("direct:publicar-simulado")
                .routeId("simulador-publicar-raw")
                .to("kafka:" + topicoRaw)
                .log("[SIMULADOR] Evento publicado em " + topicoRaw);
        }
    }
}
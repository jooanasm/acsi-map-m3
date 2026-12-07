package pt.uminho.map.painel.admin;

import org.apache.camel.builder.RouteBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Publicador Camel de eventos de alteracao de configuracao (DC6 / RNF08 / M02).
 * Notifica n1-ingestao e todas as replicas de n2-validacao atraves de map.config.updated.
 */
@Component
public class ConfigEventRoutes extends RouteBuilder {

    @Value("${map.topics.config-updated:map.config.updated}")
    private String topicoConfigUpdated;

    @Override
    public void configure() {
        from("direct:publicar-config-updated")
                .routeId("n7-p5-publicar-config-updated")
                .to("kafka:" + topicoConfigUpdated)
                .log("[N7-ADMIN] Evento de configuracao publicado em " + topicoConfigUpdated);
    }
}

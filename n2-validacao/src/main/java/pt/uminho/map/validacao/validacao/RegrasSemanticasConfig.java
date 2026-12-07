package pt.uminho.map.validacao.validacao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.uminho.map.validacao.config.RegraConfig;
import pt.uminho.map.validacao.model.RegistoCanonico;
import pt.uminho.map.validacao.model.ValidacaoException;

import java.time.Instant;
import java.time.LocalTime;

/**
 * Estrategias de validacao semantica (Filter 3 / UC.2.0.3):
 * coerencia temporal, limites geograficos configuraveis e plausibilidade operacional.
 */
@Configuration
public class RegrasSemanticasConfig {

    private static final String FASE = "VALIDACAO_SEMANTICA";
    private static final String TIPO = "SEMANTICA";

    @Bean
    public RegraValidacaoStrategy regraCoerenciaHorarios() {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SEM-001"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                LocalTime partida = LocalTime.parse(r.horaPartida());
                LocalTime chegada = LocalTime.parse(r.horaChegada());
                if (!chegada.isAfter(partida)) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "horaChegada",
                            "horaChegada (" + r.horaChegada() + ") anterior ou igual a horaPartida (" + r.horaPartida() + ")");
                }
            }
        };
    }

    @Bean
    public RegraValidacaoStrategy regraBoundingBoxGeografico(ObjectMapper objectMapper) {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SEM-002"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                double minLat = 36.9;
                double maxLat = 42.2;
                double minLon = -9.6;
                double maxLon = -6.1;

                if (cfg != null && cfg.parametrosJson() != null && !cfg.parametrosJson().isBlank()) {
                    try {
                        JsonNode n = objectMapper.readTree(cfg.parametrosJson());
                        if (n.hasNonNull("minLat")) minLat = n.get("minLat").asDouble();
                        if (n.hasNonNull("maxLat")) maxLat = n.get("maxLat").asDouble();
                        if (n.hasNonNull("minLon")) minLon = n.get("minLon").asDouble();
                        if (n.hasNonNull("maxLon")) maxLon = n.get("maxLon").asDouble();
                    } catch (Exception ignored) {
                    }
                }

                if (r.latitude() < minLat || r.latitude() > maxLat) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "latitude",
                            "Latitude " + r.latitude() + " fora dos limites [" + minLat + ", " + maxLat + "]");
                }
                if (r.longitude() < minLon || r.longitude() > maxLon) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "longitude",
                            "Longitude " + r.longitude() + " fora dos limites [" + minLon + ", " + maxLon + "]");
                }
            }
        };
    }

    @Bean
    public RegraValidacaoStrategy regraVelocidadePlausivel(ObjectMapper objectMapper) {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SEM-003"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                double min = 0.0;
                double max = 140.0;
                if (cfg != null && cfg.parametrosJson() != null && !cfg.parametrosJson().isBlank()) {
                    try {
                        JsonNode n = objectMapper.readTree(cfg.parametrosJson());
                        if (n.hasNonNull("min")) min = n.get("min").asDouble();
                        if (n.hasNonNull("max")) max = n.get("max").asDouble();
                    } catch (Exception ignored) {
                    }
                }
                if (r.velocidadeKmh() < min || r.velocidadeKmh() > max) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "velocidadeKmh",
                            "Velocidade " + r.velocidadeKmh() + " km/h fora do intervalo [" + min + ", " + max + "]");
                }
            }
        };
    }

    @Bean
    public RegraValidacaoStrategy regraCoerenciaTimestampEvento(ObjectMapper objectMapper) {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SEM-004"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                long maxFutureSeconds = 60;
                if (cfg != null && cfg.parametrosJson() != null && !cfg.parametrosJson().isBlank()) {
                    try {
                        JsonNode n = objectMapper.readTree(cfg.parametrosJson());
                        if (n.hasNonNull("maxFutureSeconds")) {
                            maxFutureSeconds = n.get("maxFutureSeconds").asLong();
                        }
                    } catch (Exception ignored) {
                    }
                }
                Instant ts;
                try {
                    ts = Instant.parse(r.timestampEvento());
                } catch (Exception e) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "timestampEvento",
                            "timestampEvento invalido: " + r.timestampEvento());
                }
                if (ts.isAfter(Instant.now().plusSeconds(maxFutureSeconds))) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "timestampEvento",
                            "timestampEvento no futuro alem de " + maxFutureSeconds + "s: " + r.timestampEvento());
                }
            }
        };
    }
}

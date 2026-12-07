package pt.uminho.map.validacao.validacao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pt.uminho.map.validacao.config.RegraConfig;
import pt.uminho.map.validacao.model.RegistoCanonico;
import pt.uminho.map.validacao.model.ValidacaoException;

import java.util.regex.Pattern;

/**
 * Estrategias de validacao sintatica (Filter 2 / UC.2.0.2):
 * completude de campos obrigatorios, tipos e formatos.
 */
@Configuration
public class RegrasSintaticasConfig {

    private static final String FASE = "VALIDACAO_SINTATICA";
    private static final String TIPO = "SINTATICA";
    private static final String DEFAULT_HORA_REGEX = "^([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]$";

    @Bean
    public RegraValidacaoStrategy regraLinhaObrigatoria() {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SIN-001"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                if (r.linhaId() == null || r.linhaId().isBlank()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "linhaId",
                            "Campo obrigatorio 'linhaId' em falta ou vazio");
                }
            }
        };
    }

    @Bean
    public RegraValidacaoStrategy regraViagemParagemObrigatorias() {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SIN-002"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                if (r.viagemId() == null || r.viagemId().isBlank()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "viagemId",
                            "Campo obrigatorio 'viagemId' em falta para fluxo ESTATICO");
                }
                if (r.paragemId() == null || r.paragemId().isBlank()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "paragemId",
                            "Campo obrigatorio 'paragemId' em falta para fluxo ESTATICO");
                }
            }
        };
    }

    @Bean
    public RegraValidacaoStrategy regraFormatoHoras(ObjectMapper objectMapper) {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SIN-003"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                String regex = extrairRegex(objectMapper, cfg);
                Pattern pattern = Pattern.compile(regex);
                if (r.horaPartida() == null || !pattern.matcher(r.horaPartida()).matches()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "horaPartida",
                            "Formato invalido em 'horaPartida': " + r.horaPartida());
                }
                if (r.horaChegada() == null || !pattern.matcher(r.horaChegada()).matches()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "horaChegada",
                            "Formato invalido em 'horaChegada': " + r.horaChegada());
                }
            }
        };
    }

    @Bean
    public RegraValidacaoStrategy regraCoordenadasObrigatorias() {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SIN-004"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                if (r.latitude() == null || r.latitude().isNaN()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "latitude",
                            "Coordenada obrigatoria 'latitude' em falta");
                }
                if (r.longitude() == null || r.longitude().isNaN()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "longitude",
                            "Coordenada obrigatoria 'longitude' em falta");
                }
            }
        };
    }

    @Bean
    public RegraValidacaoStrategy regraVeiculoVelocidadeObrigatorios() {
        return new RegraValidacaoStrategy() {
            @Override
            public String getCodigoRegra() { return "VAL-SIN-005"; }

            @Override
            public String getTipoRegra() { return TIPO; }

            @Override
            public void validar(RegistoCanonico r, RegraConfig cfg) {
                if (r.idVeiculo() == null || r.idVeiculo().isBlank()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "idVeiculo",
                            "Campo obrigatorio 'idVeiculo' em falta para fluxo TEMPO_REAL");
                }
                if (r.velocidadeKmh() == null || r.velocidadeKmh().isNaN()) {
                    throw new ValidacaoException(FASE, getCodigoRegra(), "velocidadeKmh",
                            "Campo obrigatorio 'velocidadeKmh' em falta para fluxo TEMPO_REAL");
                }
            }
        };
    }

    private String extrairRegex(ObjectMapper mapper, RegraConfig cfg) {
        if (cfg != null && cfg.parametrosJson() != null && !cfg.parametrosJson().isBlank()) {
            try {
                JsonNode node = mapper.readTree(cfg.parametrosJson());
                if (node.hasNonNull("regex")) {
                    return node.get("regex").asText();
                }
            } catch (Exception ignored) {
            }
        }
        return DEFAULT_HORA_REGEX;
    }
}

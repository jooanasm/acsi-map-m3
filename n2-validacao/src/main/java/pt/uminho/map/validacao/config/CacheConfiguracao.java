package pt.uminho.map.validacao.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cache local de leitura de regras e fontes ({O.5.0.1.d}) para filtros stateless (DC6 / RNF08).
 * Atualizada no arranque e sempre que chega evento no topico map.config.updated (RA3).
 */
@Component
public class CacheConfiguracao {

    private static final Logger log = LoggerFactory.getLogger(CacheConfiguracao.class);

    private static final Map<String, String> TRADUCOES_BASE = Map.ofEntries(
            Map.entry("REC-001", "A entidade emissora nao esta registada ou encontra-se inativa no sistema."),
            Map.entry("REC-002", "O ficheiro ou lote submetido encontra-se vazio ou num formato ilegivel."),
            Map.entry("NORM-001", "O formato dos dados submetidos ainda nao possui um conversor configurado."),
            Map.entry("NORM-002", "Nao foi possivel interpretar a estrutura do registo submetido."),
            Map.entry("VAL-SIN-001", "Falta identificar a linha ou rota de transporte neste registo."),
            Map.entry("VAL-SIN-002", "Faltam dados obrigatorios da viagem ou da paragem."),
            Map.entry("VAL-SIN-003", "O formato da hora e invalido; utilize HH:MM:SS (ex.: 08:30:00)."),
            Map.entry("VAL-SIN-004", "Faltam coordenadas geograficas validas neste registo."),
            Map.entry("VAL-SIN-005", "Faltam dados obrigatorios do veiculo ou da velocidade no evento em tempo real."),
            Map.entry("VAL-SEM-001", "A hora de chegada indicada e anterior ou igual a hora de partida."),
            Map.entry("VAL-SEM-002", "As coordenadas geograficas estao fora da area geografica valida de Portugal/Minho."),
            Map.entry("VAL-SEM-003", "A velocidade registada excede o limite operacional plausivel para transporte publico."),
            Map.entry("VAL-SEM-004", "A data/hora do evento e incoerente face ao relogio de referencia.")
    );

    private final JdbcTemplate jdbcTemplate;
    private final Map<String, RegraConfig> regras = new ConcurrentHashMap<>();
    private final Map<String, String> conversorPorFonte = new ConcurrentHashMap<>();

    public CacheConfiguracao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        inicializarDefaultsEmMemoria();
    }

    /** Construtor auxiliar para testes unitarios sem BD. */
    public static CacheConfiguracao comDefaults() {
        return new CacheConfiguracao(null);
    }

    private void inicializarDefaultsEmMemoria() {
        Map<String, RegraConfig> defaults = new LinkedHashMap<>();
        defaults.put("VAL-SIN-001", new RegraConfig("VAL-SIN-001", "SINTATICA", "AMBOS", "linhaId", "NOT_BLANK", "{}", TRADUCOES_BASE.get("VAL-SIN-001"), true));
        defaults.put("VAL-SIN-002", new RegraConfig("VAL-SIN-002", "SINTATICA", "ESTATICO", "viagemId", "NOT_BLANK_AND_STOP", "{}", TRADUCOES_BASE.get("VAL-SIN-002"), true));
        defaults.put("VAL-SIN-003", new RegraConfig("VAL-SIN-003", "SINTATICA", "ESTATICO", "horaPartida", "REGEX_HH_MM_SS", "{\"regex\":\"^([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]$\"}", TRADUCOES_BASE.get("VAL-SIN-003"), true));
        defaults.put("VAL-SIN-004", new RegraConfig("VAL-SIN-004", "SINTATICA", "AMBOS", "latitude", "COORDS_NOT_NULL", "{}", TRADUCOES_BASE.get("VAL-SIN-004"), true));
        defaults.put("VAL-SIN-005", new RegraConfig("VAL-SIN-005", "SINTATICA", "TEMPO_REAL", "idVeiculo", "VEHICLE_AND_SPEED", "{}", TRADUCOES_BASE.get("VAL-SIN-005"), true));
        defaults.put("VAL-SEM-001", new RegraConfig("VAL-SEM-001", "SEMANTICA", "ESTATICO", "horaChegada", "CHEGADA_GT_PARTIDA", "{}", TRADUCOES_BASE.get("VAL-SEM-001"), true));
        defaults.put("VAL-SEM-002", new RegraConfig("VAL-SEM-002", "SEMANTICA", "AMBOS", "latitude", "GEO_BOUNDING_BOX", "{\"minLat\":36.9,\"maxLat\":42.2,\"minLon\":-9.6,\"maxLon\":-6.1}", TRADUCOES_BASE.get("VAL-SEM-002"), true));
        defaults.put("VAL-SEM-003", new RegraConfig("VAL-SEM-003", "SEMANTICA", "TEMPO_REAL", "velocidadeKmh", "SPEED_RANGE", "{\"min\":0,\"max\":140}", TRADUCOES_BASE.get("VAL-SEM-003"), true));
        defaults.put("VAL-SEM-004", new RegraConfig("VAL-SEM-004", "SEMANTICA", "TEMPO_REAL", "timestampEvento", "EVENT_TIME_COHERENT", "{\"maxFutureSeconds\":60}", TRADUCOES_BASE.get("VAL-SEM-004"), true));
        regras.putAll(defaults);

        conversorPorFonte.put("AT-BRAGA", "CSV");
        conversorPorFonte.put("AT-B", "JSON");
        conversorPorFonte.put("SIMULADOR", "SIMULADOR");
    }

    @PostConstruct
    public void recarregar() {
        if (jdbcTemplate == null) {
            return;
        }
        try {
            var listaRegras = jdbcTemplate.query(
                    """
                    SELECT codigo_regra, tipo_regra, tipo_fluxo_alvo, campo_alvo,
                           expressao_condicao, parametros_json::text AS parametros_json,
                           mensagem_nao_tecnica, ativa
                    FROM regras_validacao
                    """,
                    (rs, rowNum) -> new RegraConfig(
                            rs.getString("codigo_regra"),
                            rs.getString("tipo_regra"),
                            rs.getString("tipo_fluxo_alvo"),
                            rs.getString("campo_alvo"),
                            rs.getString("expressao_condicao"),
                            rs.getString("parametros_json"),
                            rs.getString("mensagem_nao_tecnica"),
                            rs.getBoolean("ativa")
                    )
            );
            if (!listaRegras.isEmpty()) {
                Map<String, RegraConfig> novoMapa = new ConcurrentHashMap<>();
                for (RegraConfig r : listaRegras) {
                    novoMapa.put(r.codigoRegra().toUpperCase(Locale.ROOT), r);
                }
                regras.clear();
                regras.putAll(novoMapa);
            }

            var listaFontes = jdbcTemplate.query(
                    "SELECT id_fonte, conversor_codigo FROM fontes_dados WHERE ativa = TRUE",
                    (rs, rowNum) -> Map.entry(
                            rs.getString("id_fonte").toUpperCase(Locale.ROOT),
                            rs.getString("conversor_codigo").toUpperCase(Locale.ROOT)
                    )
            );
            if (!listaFontes.isEmpty()) {
                Map<String, String> novasFontes = new ConcurrentHashMap<>();
                for (var e : listaFontes) {
                    novasFontes.put(e.getKey(), e.getValue());
                }
                conversorPorFonte.clear();
                conversorPorFonte.putAll(novasFontes);
            }
            log.info("[N2-VALIDACAO] Cache de configuracao recarregada: {} regras, {} fontes ativas",
                    regras.size(), conversorPorFonte.size());
        } catch (Exception e) {
            log.warn("[N2-VALIDACAO] Falha ao carregar configuracao da BD (a manter cache atual): {}", e.getMessage());
        }
    }

    public Optional<RegraConfig> obterRegra(String codigoRegra) {
        if (codigoRegra == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(regras.get(codigoRegra.toUpperCase(Locale.ROOT)));
    }

    public Collection<RegraConfig> listarRegras() {
        return Collections.unmodifiableCollection(regras.values());
    }

    public Optional<String> obterConversorPorFonte(String idFonte) {
        if (idFonte == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(conversorPorFonte.get(idFonte.trim().toUpperCase(Locale.ROOT)));
    }

    public void registarFonteConversorEmMemoria(String idFonte, String conversorCodigo) {
        if (idFonte != null && !idFonte.isBlank() && conversorCodigo != null && !conversorCodigo.isBlank()) {
            conversorPorFonte.put(
                    idFonte.trim().toUpperCase(Locale.ROOT),
                    conversorCodigo.trim().toUpperCase(Locale.ROOT)
            );
        }
    }

    public Map<String, String> listarConversoresPorFonte() {
        return Collections.unmodifiableMap(conversorPorFonte);
    }

    public String traduzirMotivoNaoTecnico(String codigoRegra, String fallback) {
        if (codigoRegra != null) {
            RegraConfig cfg = regras.get(codigoRegra.toUpperCase(Locale.ROOT));
            if (cfg != null && cfg.mensagemNaoTecnica() != null && !cfg.mensagemNaoTecnica().isBlank()) {
                return cfg.mensagemNaoTecnica();
            }
            String base = TRADUCOES_BASE.get(codigoRegra.toUpperCase(Locale.ROOT));
            if (base != null) {
                return base;
            }
        }
        return (fallback != null && !fallback.isBlank())
                ? fallback
                : "O registo nao cumpriu as regras de qualidade configuradas.";
    }
}

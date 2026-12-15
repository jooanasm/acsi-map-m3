package pt.uminho.map.painel.painel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import jakarta.annotation.PostConstruct;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Servico de suporte a vista "Transformacao & Pipeline" (demonstracao ao vivo do
 * fluxo P1 -> P2 (Pipes & Filters) -> P3 (NeTEx / SIRI) com dados reais do MAP).
 */
@Service
public class TransformacaoService {

    private static final Logger log = LoggerFactory.getLogger(TransformacaoService.class);

    public record AmostraRealInfo(
            String autoridadeId,
            String nomeExibicao,
            String territorio,
            String nomeFonte,
            String formato,
            String ficheiro
    ) {}

    public record ResultadoIngestaoDemo(
            boolean sucesso,
            String mensagem,
            int entidadesEnviadas,
            int registosSubmetidos
    ) {}

    private static final List<AmostraRealInfo> AMOSTRAS_REAIS = List.of(
            new AmostraRealInfo("AT-BRAGA", "Braga — TUB (CSV)", "Municipio de Braga",
                    "Feed Estatico CSV - Braga (TUB)", "CSV", "at_braga_real.csv"),
            new AmostraRealInfo("AT-BARCELOS", "Barcelos — TUBA (CSV)", "Municipio de Barcelos",
                    "Feed Estatico CSV - Barcelos (TUBA)", "CSV", "at_barcelos_real.csv"),
            new AmostraRealInfo("AT-GUIMARAES", "Guimarães — Guimabus (JSON)", "Municipio de Guimaraes",
                    "Feed Estatico JSON - Guimaraes (Guimabus)", "JSON", "at_guimaraes_real.json"),
            new AmostraRealInfo("AT-FAMALICAO", "Vila Nova de Famalicão — MobiAve (CSV)", "Municipio de Vila Nova de Famalicao",
                    "Feed Estatico CSV - Famalicao (MobiAve)", "CSV", "at_famalicao_real.csv"),
            new AmostraRealInfo("AT-CIM-AVE", "CIM do Ave — Ave Mobilidade (JSON)", "CIM do Ave",
                    "Feed Estatico JSON - CIM do Ave (Ave Mobilidade)", "JSON", "at_cim_ave_real.json"),
            new AmostraRealInfo("AT-CIM-CAVADO", "CIM do Cávado — Mov Cávado (JSON)", "CIM do Cavado",
                    "Feed Estatico JSON - CIM do Cavado (Mov Cavado)", "JSON", "at_cim_cavado_real.json")
    );

    private final JdbcTemplate jdbcTemplate;
    private final ProducerTemplate producerTemplate;
    private final ObjectMapper prettyMapper;
    private final RestTemplate restTemplate;
    private final String ingestaoUrl;
    private final String mapRealDir;

    public TransformacaoService(
            JdbcTemplate jdbcTemplate,
            ProducerTemplate producerTemplate,
            ObjectMapper objectMapper,
            @Value("${map.ingestao.url:http://localhost:8081}") String ingestaoUrl,
            @Value("${map.real.dir:../dados-teste/map_real}") String mapRealDir) {
        this.jdbcTemplate = jdbcTemplate;
        this.producerTemplate = producerTemplate;
        this.prettyMapper = objectMapper.copy().enable(SerializationFeature.INDENT_OUTPUT);
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(3000);
        rf.setReadTimeout(8000);
        this.restTemplate = new RestTemplate(rf);
        this.ingestaoUrl = ingestaoUrl;
        this.mapRealDir = mapRealDir;
    }

    @PostConstruct
    public void garantirFontesReaisRegistadas() {
        try {
            boolean houveNovasFontes = false;
            for (AmostraRealInfo info : AMOSTRAS_REAIS) {
                jdbcTemplate.update(
                        """
                        INSERT INTO autoridades_transporte (autoridade_id, nome, territorio_concessao, ativa)
                        VALUES (?, ?, ?, TRUE)
                        ON CONFLICT (autoridade_id) DO NOTHING
                        """,
                        info.autoridadeId(), info.nomeExibicao(), info.territorio()
                );
                int inseridas = jdbcTemplate.update(
                        """
                        INSERT INTO fontes_dados (
                            id_fonte, autoridade_id, nome_fonte, tipo_fluxo,
                            is_sintetica, formato_origem, conversor_codigo, endpoint_origem, ativa
                        ) VALUES (?, ?, ?, 'ESTATICO', FALSE, ?, ?, 'INT-01', TRUE)
                        ON CONFLICT (id_fonte) DO NOTHING
                        """,
                        info.autoridadeId(), info.autoridadeId(), info.nomeFonte(), info.formato(), info.formato()
                );
                if (inseridas > 0) {
                    houveNovasFontes = true;
                    notificarAtualizacaoFonte(info);
                }
            }
            if (houveNovasFontes) {
                log.info("[N7-TRANSFORMACAO] Catalogo de autoridades/fontes reais do Minho sincronizado com a BD.");
            }
        } catch (Exception e) {
            log.warn("[N7-TRANSFORMACAO] Nao foi possivel sincronizar fontes reais no arranque: {}", e.getMessage());
        }
    }

    public List<AmostraRealInfo> listarAmostrasDisponiveis(boolean isGlobal, String autoridadeSessao) {
        if (isGlobal) {
            return AMOSTRAS_REAIS;
        }
        return AMOSTRAS_REAIS.stream()
                .filter(a -> a.autoridadeId().equalsIgnoreCase(autoridadeSessao))
                .toList();
    }

    public ResultadoIngestaoDemo ingerirAmostrasReais(String autoridadeSelecionada, boolean isGlobal, String autoridadeSessao) {
        garantirFontesReaisRegistadas();

        List<AmostraRealInfo> alvos;
        if (!isGlobal) {
            alvos = listarAmostrasDisponiveis(false, autoridadeSessao);
        } else if (autoridadeSelecionada == null || autoridadeSelecionada.isBlank() || "TODAS".equalsIgnoreCase(autoridadeSelecionada)) {
            alvos = AMOSTRAS_REAIS;
        } else {
            String alvoNorm = autoridadeSelecionada.trim().toUpperCase(Locale.ROOT);
            alvos = AMOSTRAS_REAIS.stream()
                    .filter(a -> a.autoridadeId().equals(alvoNorm))
                    .toList();
        }

        if (alvos.isEmpty()) {
            return new ResultadoIngestaoDemo(false,
                    "Não existe amostra real configurada para a entidade selecionada.", 0, 0);
        }

        int entidadesOk = 0;
        int totalRegistos = 0;
        List<String> falhas = new ArrayList<>();
        long tsBatch = System.currentTimeMillis();

        for (AmostraRealInfo info : alvos) {
            try {
                Path path = resolverFicheiroAmostra(info.ficheiro());
                if (path == null) {
                    falhas.add(info.autoridadeId() + " (ficheiro " + info.ficheiro() + " não encontrado)");
                    continue;
                }
                String conteudo = Files.readString(path, StandardCharsets.UTF_8);

                HttpHeaders headers = new HttpHeaders();
                headers.set("X-Fonte-Id", info.autoridadeId());
                headers.set("X-Formato", info.formato());
                headers.set("X-Lote-Id", "LOTE-REAL-" + info.autoridadeId() + "-" + tsBatch);
                headers.setContentType("JSON".equalsIgnoreCase(info.formato())
                        ? new MediaType("application", "json", StandardCharsets.UTF_8)
                        : new MediaType("text", "plain", StandardCharsets.UTF_8));

                HttpEntity<String> request = new HttpEntity<>(conteudo, headers);
                ResponseEntity<Map> resp = restTemplate.postForEntity(ingestaoUrl + "/api/ingest", request, Map.class);

                if (resp.getStatusCode().is2xxSuccessful()) {
                    entidadesOk++;
                    if (resp.getBody() != null && resp.getBody().get("totalRegistos") instanceof Number n) {
                        totalRegistos += n.intValue();
                    }
                } else {
                    falhas.add(info.autoridadeId() + " (HTTP " + resp.getStatusCode().value() + ")");
                }
            } catch (Exception e) {
                log.warn("[N7-TRANSFORMACAO] Falha ao submeter amostra {}: {}", info.autoridadeId(), e.getMessage());
                falhas.add(info.autoridadeId() + " (" + e.getMessage() + ")");
            }
        }

        if (entidadesOk > 0) {
            // Aguardar brevemente o processamento assincrono Kafka -> n2-validacao -> PostgreSQL
            try {
                Thread.sleep(1600L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        if (entidadesOk == 0) {
            return new ResultadoIngestaoDemo(false,
                    "Não foi possível ingerir as amostras em n1-ingestao: " + String.join("; ", falhas), 0, 0);
        }

        String msg = String.format(
                "Ingestão concluída: %d entidade(s) do MAP submetida(s) (%d registos reais enviados para o pipeline Kafka → n2-validacao).",
                entidadesOk, totalRegistos);
        if (!falhas.isEmpty()) {
            msg += " Avisos: " + String.join("; ", falhas);
        }
        return new ResultadoIngestaoDemo(true, msg, entidadesOk, totalRegistos);
    }

    public PipelineMetricas obterMetricasPipeline(String autoridadeFiltro) {
        long validosP2 = queryLong(
                autoridadeFiltro == null
                        ? "SELECT COUNT(*) FROM registos_validos WHERE estado_validacao = 'VALIDO'"
                        : "SELECT COUNT(*) FROM registos_validos WHERE estado_validacao = 'VALIDO' AND UPPER(autoridade_id) = UPPER(?)",
                autoridadeFiltro
        );
        long rejeitadosP2 = queryLong(
                autoridadeFiltro == null
                        ? "SELECT COUNT(*) FROM registos_rejeitados"
                        : "SELECT COUNT(*) FROM registos_rejeitados WHERE UPPER(autoridade_id) = UPPER(?)",
                autoridadeFiltro
        );
        long rejeitadosValidacaoP2 = queryLong(
                autoridadeFiltro == null
                        ? "SELECT COUNT(*) FROM registos_rejeitados WHERE fase_falha IN ('VALIDACAO_SINTATICA', 'VALIDACAO_SEMANTICA')"
                        : "SELECT COUNT(*) FROM registos_rejeitados WHERE fase_falha IN ('VALIDACAO_SINTATICA', 'VALIDACAO_SEMANTICA') AND UPPER(autoridade_id) = UPPER(?)",
                autoridadeFiltro
        );
        long rejeitadosNormalizacaoP2 = queryLong(
                autoridadeFiltro == null
                        ? "SELECT COUNT(*) FROM registos_rejeitados WHERE fase_falha = 'NORMALIZACAO'"
                        : "SELECT COUNT(*) FROM registos_rejeitados WHERE fase_falha = 'NORMALIZACAO' AND UPPER(autoridade_id) = UPPER(?)",
                autoridadeFiltro
        );
        long rejeitadosIngestaoP1 = queryLong(
                autoridadeFiltro == null
                        ? "SELECT COUNT(*) FROM registos_rejeitados WHERE fase_falha = 'INGESTAO'"
                        : "SELECT COUNT(*) FROM registos_rejeitados WHERE fase_falha = 'INGESTAO' AND UPPER(autoridade_id) = UPPER(?)",
                autoridadeFiltro
        );
        double latMediaNormMs = queryDouble(
                autoridadeFiltro == null
                        ? "SELECT COALESCE(AVG(duracao_normalizacao_ms), 0) FROM registos_validos WHERE duracao_normalizacao_ms IS NOT NULL"
                        : "SELECT COALESCE(AVG(duracao_normalizacao_ms), 0) FROM registos_validos WHERE duracao_normalizacao_ms IS NOT NULL AND UPPER(autoridade_id) = UPPER(?)",
                autoridadeFiltro
        );
        double latMediaPipeMs = queryDouble(
                autoridadeFiltro == null
                        ? "SELECT COALESCE(AVG(duracao_pipeline_ms), 0) FROM registos_validos WHERE duracao_pipeline_ms IS NOT NULL"
                        : "SELECT COALESCE(AVG(duracao_pipeline_ms), 0) FROM registos_validos WHERE duracao_pipeline_ms IS NOT NULL AND UPPER(autoridade_id) = UPPER(?)",
                autoridadeFiltro
        );
        long normalizadosP2 = validosP2 + rejeitadosValidacaoP2;
        long retidosAntesNormalizacao = Math.max(0L, rejeitadosP2 - rejeitadosValidacaoP2);

        // Lotes distintos realmente presentes nos registos processados (garante sempre lotes <= registos)
        long lotesP1;
        if (autoridadeFiltro == null) {
            lotesP1 = queryLong(
                    """
                    SELECT COUNT(DISTINCT id_lote) FROM (
                        SELECT id_lote FROM registos_validos WHERE estado_validacao = 'VALIDO'
                        UNION
                        SELECT id_lote FROM registos_rejeitados
                    ) lotes
                    """,
                    null
            );
        } else {
            String aut = autoridadeFiltro.trim();
            Long res = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(DISTINCT id_lote) FROM (
                        SELECT id_lote FROM registos_validos WHERE estado_validacao = 'VALIDO' AND UPPER(autoridade_id) = UPPER(?)
                        UNION
                        SELECT id_lote FROM registos_rejeitados WHERE UPPER(autoridade_id) = UPPER(?)
                    ) lotes
                    """,
                    Long.class,
                    aut, aut
            );
            lotesP1 = res != null ? res : 0L;
        }

        long exportadosP3;
        long conjuntosNetexP3;
        long conjuntosSiriP3;
        if (autoridadeFiltro == null) {
            exportadosP3 = queryLong(
                    """
                    SELECT COUNT(DISTINCT v.id_registo)
                    FROM conjuntos_exportacao c
                    JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                    JOIN registos_validos v ON v.id_registo = elem.id_reg
                    WHERE c.estado_envio = 'CONFIRMADO'
                      AND v.estado_validacao = 'VALIDO'
                    """,
                    null
            );
            conjuntosNetexP3 = queryLong(
                    "SELECT COUNT(*) FROM conjuntos_exportacao WHERE estado_envio = 'CONFIRMADO' AND UPPER(formato) = 'NETEX'",
                    null
            );
            conjuntosSiriP3 = queryLong(
                    "SELECT COUNT(*) FROM conjuntos_exportacao WHERE estado_envio = 'CONFIRMADO' AND UPPER(formato) = 'SIRI'",
                    null
            );
        } else {
            exportadosP3 = queryLong(
                    """
                    SELECT COUNT(DISTINCT v.id_registo)
                    FROM conjuntos_exportacao c
                    JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                    JOIN registos_validos v ON v.id_registo = elem.id_reg
                    WHERE c.estado_envio = 'CONFIRMADO'
                      AND v.estado_validacao = 'VALIDO'
                      AND UPPER(v.autoridade_id) = UPPER(?)
                    """,
                    autoridadeFiltro
            );
            conjuntosNetexP3 = queryLong(
                    """
                    SELECT COUNT(DISTINCT c.conjunto_id)
                    FROM conjuntos_exportacao c
                    JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                    JOIN registos_validos v ON v.id_registo = elem.id_reg
                    WHERE c.estado_envio = 'CONFIRMADO'
                      AND UPPER(c.formato) = 'NETEX'
                      AND v.estado_validacao = 'VALIDO'
                      AND UPPER(v.autoridade_id) = UPPER(?)
                    """,
                    autoridadeFiltro
            );
            conjuntosSiriP3 = queryLong(
                    """
                    SELECT COUNT(DISTINCT c.conjunto_id)
                    FROM conjuntos_exportacao c
                    JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                    JOIN registos_validos v ON v.id_registo = elem.id_reg
                    WHERE c.estado_envio = 'CONFIRMADO'
                      AND UPPER(c.formato) = 'SIRI'
                      AND v.estado_validacao = 'VALIDO'
                      AND UPPER(v.autoridade_id) = UPPER(?)
                    """,
                    autoridadeFiltro
            );
        }

        exportadosP3 = Math.min(exportadosP3, validosP2);
        long conjuntosConfirmadosP3 = conjuntosNetexP3 + conjuntosSiriP3;

        // Total processado reconciliado: Válidos + Rejeitados == Normalizados + Retidos na receção/normalização
        long totalProcessadosP1 = validosP2 + rejeitadosP2;
        lotesP1 = Math.min(lotesP1, totalProcessadosP1);
        return new PipelineMetricas(
                totalProcessadosP1,
                lotesP1,
                rejeitadosIngestaoP1,
                normalizadosP2,
                rejeitadosNormalizacaoP2,
                retidosAntesNormalizacao,
                latMediaNormMs,
                latMediaPipeMs,
                validosP2,
                rejeitadosValidacaoP2,
                rejeitadosP2,
                exportadosP3,
                conjuntosConfirmadosP3,
                conjuntosNetexP3,
                conjuntosSiriP3
        );
    }

    public List<RegistoTransformacaoView> listarRegistosTransformacao(String autoridadeFiltro, int limite) {
        int base = Math.max(12, Math.min(limite, 40));
        int limValEstatico = Math.min(24, base);
        int limValTempoReal = Math.min(20, base);
        int limRejValidacao = Math.min(20, base);
        int limRejNorm = Math.min(12, base);

        // Mapa auxiliar: id_registo -> [estado_envio, conjunto_id]
        Map<String, String[]> estadoNapPorRegisto = carregarMapaExportacaoNap();

        Map<String, RegistoTransformacaoView> porId = new LinkedHashMap<>();

        // 1a. Registos validos estaticos recentes (CSV / JSON) — garante que o simulador continuo nao os expulsa da amostra
        String sqlValidosBase =
                """
                SELECT v.id_registo, v.id_lote, v.autoridade_id, v.tipo_fluxo,
                       COALESCE(v.formato_origem, l.formato_recebido, f.formato_origem,
                                CASE WHEN v.tipo_fluxo = 'TEMPO_REAL' THEN 'SIMULADOR' ELSE 'CSV' END) AS formato_entrada,
                       v.conversor_usado, v.duracao_normalizacao_ms, v.duracao_pipeline_ms, v.payload_original,
                       v.linha_id, v.viagem_id, v.paragem_id, v.hora_partida, v.hora_chegada,
                       v.id_veiculo, v.velocidade_kmh, v.atraso_segundos,
                       v.latitude, v.longitude, v.timestamp_evento, v.timestamp_validacao,
                       v.payload_canonico::text AS payload_canonico
                FROM registos_validos v
                LEFT JOIN lotes_rececao l ON l.id_lote = v.id_lote
                LEFT JOIN fontes_dados f ON f.id_fonte = v.id_fonte
                WHERE v.estado_validacao = 'VALIDO'
                """;

        for (RegistoTransformacaoView r : consultarValidosPorFluxo(sqlValidosBase, autoridadeFiltro, "ESTATICO", limValEstatico, estadoNapPorRegisto)) {
            porId.putIfAbsent(r.idRegisto(), r);
        }

        // 1b. Registos validos em tempo real recentes (SIMULADOR)
        for (RegistoTransformacaoView r : consultarValidosPorFluxo(sqlValidosBase, autoridadeFiltro, "TEMPO_REAL", limValTempoReal, estadoNapPorRegisto)) {
            porId.putIfAbsent(r.idRegisto(), r);
        }

        // 2a. Registos rejeitados em validacao / ingestao recentes
        String sqlRejBase =
                """
                SELECT r.id_rejeicao, r.id_lote, r.autoridade_id,
                       COALESCE(r.formato_origem, l.formato_recebido, f.formato_origem, 'DESCONHECIDO') AS formato_entrada,
                       r.conversor_usado,
                       r.fase_falha, r.codigo_regra, r.campo_afetado,
                       r.motivo_tecnico, r.motivo_nao_tecnico,
                       r.payload_original, r.data_hora_rejeicao
                FROM registos_rejeitados r
                LEFT JOIN lotes_rececao l ON l.id_lote = r.id_lote
                LEFT JOIN fontes_dados f ON f.id_fonte = r.id_fonte
                WHERE 1=1
                """;

        for (RegistoTransformacaoView r : consultarRejeitadosPorFase(sqlRejBase, autoridadeFiltro, false, limRejValidacao)) {
            porId.putIfAbsent(r.idRegisto(), r);
        }

        // 2b. Registos rejeitados em NORMALIZACAO recentes (garante sempre resultados no filtro "Falhas NORM")
        for (RegistoTransformacaoView r : consultarRejeitadosPorFase(sqlRejBase, autoridadeFiltro, true, limRejNorm)) {
            porId.putIfAbsent(r.idRegisto(), r);
        }

        List<RegistoTransformacaoView> combinados = new ArrayList<>(porId.values());
        combinados.sort(Comparator.comparing(RegistoTransformacaoView::timestamp).reversed());
        return combinados;
    }

    private List<RegistoTransformacaoView> consultarValidosPorFluxo(
            String sqlBase,
            String autoridadeFiltro,
            String tipoFluxo,
            int lim,
            Map<String, String[]> estadoNapPorRegisto) {
        StringBuilder sql = new StringBuilder(sqlBase);
        List<Object> params = new ArrayList<>();
        sql.append(" AND UPPER(COALESCE(v.tipo_fluxo, 'ESTATICO')) = UPPER(?)");
        params.add(tipoFluxo);
        if (autoridadeFiltro != null && !autoridadeFiltro.isBlank()) {
            sql.append(" AND UPPER(v.autoridade_id) = UPPER(?)");
            params.add(autoridadeFiltro.trim());
        }
        sql.append(" ORDER BY v.timestamp_validacao DESC LIMIT ?");
        params.add(lim);
        return jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> mapValidoTransformacao(rs, estadoNapPorRegisto),
                params.toArray()
        );
    }

    private List<RegistoTransformacaoView> consultarRejeitadosPorFase(
            String sqlBase,
            String autoridadeFiltro,
            boolean apenasNormalizacao,
            int lim) {
        StringBuilder sql = new StringBuilder(sqlBase);
        List<Object> params = new ArrayList<>();
        if (apenasNormalizacao) {
            sql.append(" AND UPPER(COALESCE(r.fase_falha, '')) = 'NORMALIZACAO'");
        } else {
            sql.append(" AND UPPER(COALESCE(r.fase_falha, '')) <> 'NORMALIZACAO'");
        }
        if (autoridadeFiltro != null && !autoridadeFiltro.isBlank()) {
            sql.append(" AND UPPER(r.autoridade_id) = UPPER(?)");
            params.add(autoridadeFiltro.trim());
        }
        sql.append(" ORDER BY r.data_hora_rejeicao DESC LIMIT ?");
        params.add(lim);
        return jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> mapRejeitadoTransformacao(rs),
                params.toArray()
        );
    }

    public Optional<RegistoTransformacaoView> procurarRegistoPorId(String idProcurado, String autoridadeFiltro) {
        if (idProcurado == null || idProcurado.isBlank()) {
            return Optional.empty();
        }
        String idLimpo = idProcurado.trim();
        Map<String, String[]> estadoNapPorRegisto = carregarMapaExportacaoNap();

        StringBuilder sqlVal = new StringBuilder(
                """
                SELECT v.id_registo, v.id_lote, v.autoridade_id, v.tipo_fluxo,
                       COALESCE(v.formato_origem, l.formato_recebido, f.formato_origem,
                                CASE WHEN v.tipo_fluxo = 'TEMPO_REAL' THEN 'SIMULADOR' ELSE 'CSV' END) AS formato_entrada,
                       v.conversor_usado, v.duracao_normalizacao_ms, v.duracao_pipeline_ms, v.payload_original,
                       v.linha_id, v.viagem_id, v.paragem_id, v.hora_partida, v.hora_chegada,
                       v.id_veiculo, v.velocidade_kmh, v.atraso_segundos,
                       v.latitude, v.longitude, v.timestamp_evento, v.timestamp_validacao,
                       v.payload_canonico::text AS payload_canonico
                FROM registos_validos v
                LEFT JOIN lotes_rececao l ON l.id_lote = v.id_lote
                LEFT JOIN fontes_dados f ON f.id_fonte = v.id_fonte
                WHERE v.id_registo = ?
                """
        );
        List<Object> paramsVal = new ArrayList<>();
        paramsVal.add(idLimpo);
        if (autoridadeFiltro != null && !autoridadeFiltro.isBlank()) {
            sqlVal.append(" AND UPPER(v.autoridade_id) = UPPER(?)");
            paramsVal.add(autoridadeFiltro.trim());
        }
        sqlVal.append(" LIMIT 1");

        List<RegistoTransformacaoView> encontradosVal = jdbcTemplate.query(
                sqlVal.toString(),
                (rs, rowNum) -> mapValidoTransformacao(rs, estadoNapPorRegisto),
                paramsVal.toArray()
        );
        if (!encontradosVal.isEmpty()) {
            return Optional.of(encontradosVal.get(0));
        }

        StringBuilder sqlRej = new StringBuilder(
                """
                SELECT r.id_rejeicao, r.id_lote, r.autoridade_id,
                       COALESCE(r.formato_origem, l.formato_recebido, f.formato_origem, 'DESCONHECIDO') AS formato_entrada,
                       r.conversor_usado,
                       r.fase_falha, r.codigo_regra, r.campo_afetado,
                       r.motivo_tecnico, r.motivo_nao_tecnico,
                       r.payload_original, r.data_hora_rejeicao
                FROM registos_rejeitados r
                LEFT JOIN lotes_rececao l ON l.id_lote = r.id_lote
                LEFT JOIN fontes_dados f ON f.id_fonte = r.id_fonte
                WHERE (r.id_rejeicao = ? OR r.id_registo = ?)
                """
        );
        List<Object> paramsRej = new ArrayList<>();
        paramsRej.add(idLimpo);
        paramsRej.add(idLimpo);
        if (autoridadeFiltro != null && !autoridadeFiltro.isBlank()) {
            sqlRej.append(" AND UPPER(r.autoridade_id) = UPPER(?)");
            paramsRej.add(autoridadeFiltro.trim());
        }
        sqlRej.append(" ORDER BY r.data_hora_rejeicao DESC LIMIT 1");

        List<RegistoTransformacaoView> encontradosRej = jdbcTemplate.query(
                sqlRej.toString(),
                (rs, rowNum) -> mapRejeitadoTransformacao(rs),
                paramsRej.toArray()
        );
        return encontradosRej.isEmpty() ? Optional.empty() : Optional.of(encontradosRej.get(0));
    }

    private RegistoTransformacaoView mapValidoTransformacao(
            java.sql.ResultSet rs,
            Map<String, String[]> estadoNapPorRegisto) throws java.sql.SQLException {
        String idReg = rs.getString("id_registo");
        String idLote = rs.getString("id_lote");
        String aut = rs.getString("autoridade_id");
        String tipoFluxo = rs.getString("tipo_fluxo");
        String formatoEntrada = rs.getString("formato_entrada");
        String conversorCol = rs.getString("conversor_usado");
        String conversorUsado = (conversorCol != null && !conversorCol.isBlank())
                ? conversorCol
                : resolverConversorPadrao(formatoEntrada);
        Double durNormMs = rs.getObject("duracao_normalizacao_ms") != null ? rs.getDouble("duracao_normalizacao_ms") : null;
        Double durPipeMs = rs.getObject("duracao_pipeline_ms") != null ? rs.getDouble("duracao_pipeline_ms") : null;
        String payloadOrig = rs.getString("payload_original");
        String linhaId = rs.getString("linha_id");
        String viagemId = rs.getString("viagem_id");
        String paragemId = rs.getString("paragem_id");
        String horaPartida = rs.getString("hora_partida");
        String horaChegada = rs.getString("hora_chegada");
        String idVeiculo = rs.getString("id_veiculo");
        Double vel = rs.getObject("velocidade_kmh") != null ? rs.getDouble("velocidade_kmh") : null;
        Integer atraso = rs.getObject("atraso_segundos") != null ? rs.getInt("atraso_segundos") : null;
        double lat = rs.getDouble("latitude");
        double lon = rs.getDouble("longitude");
        Timestamp tsEv = rs.getTimestamp("timestamp_evento");
        Timestamp tsVal = rs.getTimestamp("timestamp_validacao");
        String tsEvStr = tsEv != null ? tsEv.toInstant().toString() : "";
        String tsValStr = tsVal != null ? tsVal.toInstant().toString() : "";

        boolean temBrutoReal = payloadOrig != null && !payloadOrig.isBlank();
        String bruto = temBrutoReal
                ? formatarPayloadBrutoOriginal(formatoEntrada, payloadOrig)
                : reconstruirPayloadBruto(
                        formatoEntrada, tipoFluxo, aut, linhaId, viagemId, paragemId,
                        horaPartida, horaChegada, idVeiculo, vel, atraso, lat, lon, tsEvStr
                );
        String canonicoPretty = formatarJsonBonito(rs.getString("payload_canonico"));

        String[] napInfo = estadoNapPorRegisto.get(idReg);
        String estadoNap = napInfo != null ? napInfo[0] : "EM_AGREGACAO";
        String conjuntoId = napInfo != null ? napInfo[1] : ("CONJ-" + aut + "-PREVIEW");

        String formatoNap = "TEMPO_REAL".equalsIgnoreCase(tipoFluxo) ? "SIRI" : "NETEX";
        String xmlNap = "TEMPO_REAL".equalsIgnoreCase(tipoFluxo)
                ? gerarSiriXml(conjuntoId, aut, linhaId, idVeiculo, lat, lon, vel, atraso, tsEvStr)
                : gerarNetexXml(conjuntoId, aut, linhaId, viagemId, paragemId, horaPartida, horaChegada, lat, lon);

        return new RegistoTransformacaoView(
                idReg, idLote, aut, tipoFluxo, formatoEntrada,
                conversorUsado, durNormMs, durPipeMs, temBrutoReal,
                "VALIDO",
                linhaId, null, null, null, tsValStr,
                bruto, canonicoPretty,
                true, true, true,
                formatoNap, xmlNap, estadoNap
        );
    }

    private RegistoTransformacaoView mapRejeitadoTransformacao(java.sql.ResultSet rs) throws java.sql.SQLException {
        String idRej = rs.getString("id_rejeicao");
        String idLote = rs.getString("id_lote");
        String aut = rs.getString("autoridade_id");
        String formatoEntrada = rs.getString("formato_entrada");
        String conversorCol = rs.getString("conversor_usado");
        String fase = rs.getString("fase_falha");
        String conversorUsado = (conversorCol != null && !conversorCol.isBlank())
                ? conversorCol
                : ("INGESTAO".equalsIgnoreCase(fase) ? "—" : resolverConversorPadrao(formatoEntrada));
        String codRegra = rs.getString("codigo_regra");
        String campo = rs.getString("campo_afetado");
        String motivoTec = rs.getString("motivo_tecnico");
        String motivoClaro = RepositorioPainel.normalizarMotivoPt(rs.getString("motivo_nao_tecnico"));
        String payloadOrig = rs.getString("payload_original");
        Timestamp tsRej = rs.getTimestamp("data_hora_rejeicao");
        String tsStr = tsRej != null ? tsRej.toInstant().toString() : "";

        boolean f1Ok = !"INGESTAO".equals(fase) && !"NORMALIZACAO".equals(fase);
        boolean f2Ok = f1Ok && !"VALIDACAO_SINTATICA".equals(fase);
        boolean f3Ok = false;

        boolean temBrutoReal = payloadOrig != null && !payloadOrig.isBlank();
        String bruto = temBrutoReal
                ? formatarPayloadBrutoOriginal(formatoEntrada, payloadOrig)
                : "// Payload original indisponível (rejeição ao nível do lote)";

        Map<String, Object> diag = new LinkedHashMap<>();
        diag.put("estadoValidacao", "REJEITADO");
        diag.put("faseFalha", fase);
        diag.put("codigoRegra", codRegra);
        diag.put("conversorAplicado", conversorUsado);
        diag.put("campoAfetado", campo != null ? campo : "—");
        diag.put("motivoNaoTecnico", motivoClaro);
        diag.put("motivoTecnico", motivoTec);
        String diagJson = serializarBonito(diag);

        String napRetido = """
                <!-- BARREIRA DE QUALIDADE (P2 -> P3) -->
                <!-- Registo retido em registos_rejeitados: não exportado para o NAP -->
                <!-- Regra violada: %s (%s) -->
                <!-- Explicação: %s -->""".formatted(codRegra, fase, motivoClaro);

        String tipoFluxoRej = "SIMULADOR".equalsIgnoreCase(formatoEntrada) ? "TEMPO_REAL" : "ESTATICO";
        return new RegistoTransformacaoView(
                idRej, idLote, aut, tipoFluxoRej, formatoEntrada,
                conversorUsado, null, null, temBrutoReal,
                "REJEITADO",
                campo != null ? campo : "—", codRegra, fase, motivoClaro, tsStr,
                bruto, diagJson,
                f1Ok, f2Ok, f3Ok,
                "RETIDO", napRetido, "RETIDO"
        );
    }

    private Map<String, String[]> carregarMapaExportacaoNap() {
        Map<String, String[]> mapa = new HashMap<>();
        try {
            jdbcTemplate.query(
                    """
                    SELECT elem.id_reg, c.estado_envio, c.conjunto_id
                    FROM conjuntos_exportacao c
                    JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                    ORDER BY c.data_hora_criacao DESC
                    """,
                    rs -> {
                        String idReg = rs.getString("id_reg");
                        mapa.putIfAbsent(idReg, new String[]{rs.getString("estado_envio"), rs.getString("conjunto_id")});
                    }
            );
        } catch (Exception e) {
            log.debug("[N7-TRANSFORMACAO] Falha ao ler mapa de exportacao NAP: {}", e.getMessage());
        }
        return mapa;
    }

    private String reconstruirPayloadBruto(
            String formatoEntrada, String tipoFluxo, String aut,
            String linhaId, String viagemId, String paragemId,
            String horaPartida, String horaChegada,
            String idVeiculo, Double velocidade, Integer atraso,
            double lat, double lon, String timestampEvento) {

        if ("TEMPO_REAL".equalsIgnoreCase(tipoFluxo) || "SIMULADOR".equalsIgnoreCase(formatoEntrada)) {
            Map<String, Object> sim = new LinkedHashMap<>();
            sim.put("autoridadeId", aut);
            sim.put("idVeiculo", idVeiculo);
            sim.put("linhaId", linhaId);
            sim.put("latitude", lat);
            sim.put("longitude", lon);
            sim.put("velocidadeKmh", velocidade);
            sim.put("atrasoSegundos", atraso != null ? atraso : 0);
            sim.put("timestampEvento", timestampEvento);
            return serializarBonito(sim);
        }
        if ("JSON".equalsIgnoreCase(formatoEntrada)) {
            Map<String, Object> raw = new LinkedHashMap<>();
            raw.put("codigoLinha", linhaId);
            raw.put("codigoViagem", viagemId);
            raw.put("codigoParagem", paragemId);
            raw.put("partida", horaPartida);
            raw.put("chegada", horaChegada);
            raw.put("lat", lat);
            raw.put("lon", lon);
            return serializarBonito(raw);
        }
        return "autoridadeId,linhaId,viagemId,paragemId,horaPartida,horaChegada,latitude,longitude\n"
                + String.join(",",
                nvl(aut), nvl(linhaId), nvl(viagemId), nvl(paragemId),
                nvl(horaPartida), nvl(horaChegada), String.valueOf(lat), String.valueOf(lon));
    }

    private String gerarNetexXml(
            String conjuntoId, String aut, String linhaId, String viagemId,
            String paragemId, String horaPartida, String horaChegada,
            double lat, double lon) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <PublicationDelivery version="1.0-min" xmlns="http://www.netex.org.uk/netex">
                  <ParticipantRef>MAP-MINHO</ParticipantRef>
                  <dataObjects>
                    <ServiceFrame id="%s" version="1">
                      <scheduledStopPoints>
                        <ScheduledStopPoint id="%s">
                          <AuthorityRef>%s</AuthorityRef>
                          <LineRef>%s</LineRef>
                          <ServiceJourneyRef>%s</ServiceJourneyRef>
                          <DepartureTime>%s</DepartureTime>
                          <ArrivalTime>%s</ArrivalTime>
                          <Location>
                            <Latitude>%s</Latitude>
                            <Longitude>%s</Longitude>
                          </Location>
                        </ScheduledStopPoint>
                      </scheduledStopPoints>
                    </ServiceFrame>
                  </dataObjects>
                </PublicationDelivery>""".formatted(
                esc(conjuntoId), esc(paragemId), esc(aut), esc(linhaId),
                esc(viagemId), esc(horaPartida), esc(horaChegada), lat, lon);
    }

    private String gerarSiriXml(
            String conjuntoId, String aut, String linhaId, String idVeiculo,
            double lat, double lon, Double velocidade, Integer atraso, String tsEvento) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <Siri version="2.0-min" xmlns="http://www.siri.org.uk/siri">
                  <ServiceDelivery>
                    <ProducerRef>MAP-MINHO</ProducerRef>
                    <VehicleMonitoringDelivery version="2.0-min" id="%s">
                      <VehicleActivity>
                        <RecordedAtTime>%s</RecordedAtTime>
                        <MonitoredVehicleJourney>
                          <OperatorRef>%s</OperatorRef>
                          <LineRef>%s</LineRef>
                          <VehicleRef>%s</VehicleRef>
                          <VehicleLocation>
                            <Latitude>%s</Latitude>
                            <Longitude>%s</Longitude>
                          </VehicleLocation>
                          <VelocityKmh>%s</VelocityKmh>
                          <DelaySeconds>%s</DelaySeconds>
                        </MonitoredVehicleJourney>
                      </VehicleActivity>
                    </VehicleMonitoringDelivery>
                  </ServiceDelivery>
                </Siri>""".formatted(
                esc(conjuntoId), esc(tsEvento), esc(aut), esc(linhaId),
                esc(idVeiculo), lat, lon,
                velocidade != null ? velocidade : 0.0,
                atraso != null ? atraso : 0);
    }

    private Path resolverFicheiroAmostra(String ficheiro) {
        List<Path> candidatos = List.of(
                Path.of(mapRealDir, ficheiro),
                Path.of("/app/dados-teste/map_real", ficheiro),
                Path.of("dados-teste/map_real", ficheiro),
                Path.of("../dados-teste/map_real", ficheiro)
        );
        for (Path p : candidatos) {
            if (Files.isRegularFile(p)) {
                return p;
            }
        }
        return null;
    }

    private void notificarAtualizacaoFonte(AmostraRealInfo info) {
        try {
            Map<String, Object> evento = new LinkedHashMap<>();
            evento.put("eventoId", UUID.randomUUID().toString());
            evento.put("tipoAlteracao", "FONTE_ATUALIZADA");
            evento.put("entidadeId", info.autoridadeId());
            evento.put("administrador", "Sistema MAP (Seed Real)");
            evento.put("detalhes", Map.of(
                    "idFonte", info.autoridadeId(),
                    "autoridadeId", info.autoridadeId(),
                    "formatoOrigem", info.formato(),
                    "conversorCodigo", info.formato(),
                    "tipoFluxo", "ESTATICO",
                    "ativa", true
            ));
            evento.put("timestampAlteracao", Instant.now().toString());
            String json = prettyMapper.writeValueAsString(evento);
            producerTemplate.sendBodyAndHeader("direct:publicar-config-updated", json, KafkaConstants.KEY, info.autoridadeId());
        } catch (Exception e) {
            log.debug("[N7-TRANSFORMACAO] Aviso ao publicar FONTE_ATUALIZADA para {}: {}", info.autoridadeId(), e.getMessage());
        }
    }

    private double queryDouble(String sql, String autoridadeFiltro) {
        try {
            Double res = autoridadeFiltro == null
                    ? jdbcTemplate.queryForObject(sql, Double.class)
                    : jdbcTemplate.queryForObject(sql, Double.class, autoridadeFiltro.trim());
            return res != null ? Math.round(res * 1000.0) / 1000.0 : 0.0;
        } catch (Exception e) {
            return 0.0;
        }
    }

    private String resolverConversorPadrao(String formatoEntrada) {
        if (formatoEntrada == null) return "RegistryConversores";
        return switch (formatoEntrada.trim().toUpperCase(Locale.ROOT)) {
            case "CSV" -> "ConversorCsv";
            case "JSON" -> "ConversorJson";
            case "SIMULADOR" -> "ConversorSimulador";
            default -> "RegistryConversores (" + formatoEntrada + ")";
        };
    }

    private String formatarPayloadBrutoOriginal(String formatoEntrada, String payloadOrig) {
        String trimmed = payloadOrig.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return formatarJsonBonito(trimmed);
        }
        if ("CSV".equalsIgnoreCase(formatoEntrada) && !trimmed.toLowerCase(Locale.ROOT).startsWith("autoridadeid,")) {
            return "autoridadeId,linhaId,viagemId,paragemId,horaPartida,horaChegada,latitude,longitude\n" + trimmed;
        }
        return trimmed;
    }

    private long queryLong(String sql, String autoridadeFiltro) {
        try {
            Long res = autoridadeFiltro == null
                    ? jdbcTemplate.queryForObject(sql, Long.class)
                    : jdbcTemplate.queryForObject(sql, Long.class, autoridadeFiltro.trim());
            return res != null ? res : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    private String formatarJsonBonito(String json) {
        if (json == null || json.isBlank()) return "{}";
        try {
            Object obj = prettyMapper.readValue(json, Object.class);
            return prettyMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return json;
        }
    }

    private String formatarJsonSePossivel(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return formatarJsonBonito(trimmed);
        }
        return raw;
    }

    private String serializarBonito(Object obj) {
        try {
            return prettyMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }

    private String nvl(String v) {
        return v != null ? v : "";
    }

    private String esc(String valor) {
        if (valor == null) return "";
        return valor.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}

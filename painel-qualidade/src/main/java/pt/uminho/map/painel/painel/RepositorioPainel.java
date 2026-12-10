package pt.uminho.map.painel.painel;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Consultas de leitura para o Painel de Qualidade (P4 - UC.4.0.2 e UC.4.0.3).
 * Le de {O.2.0.4.d} (registos_validos), {O.2.1.2.d} (registos_rejeitados)
 * e {O.3.0.4.d} (conjuntos_exportacao, conforme decisao M01).
 */
@Repository
public class RepositorioPainel {

    private final JdbcTemplate jdbcTemplate;

    public RepositorioPainel(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public ResumoQualidade obterResumo(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            String motivo) {

        long aceites = contarAceites(autoridadeFiltro, dataInicio, dataFim);
        long rejeitados = contarRejeitados(autoridadeFiltro, dataInicio, dataFim, motivo);
        long exportados = Math.min(contarExportadosNap(autoridadeFiltro), aceites);
        long pendentesRetry = contarConjuntosRetry(autoridadeFiltro);
        double taxa = ResumoQualidade.calcularTaxa(aceites, rejeitados);

        return new ResumoQualidade(
                autoridadeFiltro != null ? autoridadeFiltro : "GLOBAL",
                aceites,
                rejeitados,
                taxa,
                exportados,
                pendentesRetry
        );
    }

    public ResumoQualidade obterResumoParaAutoridades(
            Set<String> autoridadesIn,
            String dataInicio,
            String dataFim,
            String motivo) {

        long aceites = contarAceitesEmConjunto(autoridadesIn, dataInicio, dataFim);
        long rejeitados = contarRejeitadosEmConjunto(autoridadesIn, dataInicio, dataFim, motivo);
        long exportados = Math.min(contarExportadosNapEmConjunto(autoridadesIn), aceites);
        long pendentesRetry = contarConjuntosRetry(null);
        double taxa = ResumoQualidade.calcularTaxa(aceites, rejeitados);

        return new ResumoQualidade(
                "ENTIDADES_REAIS_MAP",
                aceites,
                rejeitados,
                taxa,
                exportados,
                pendentesRetry
        );
    }

    public List<RegistoRejeicaoView> listarRejeicoes(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            String motivo,
            int limite) {

        return listarRejeicoes(autoridadeFiltro, dataInicio, dataFim, motivo, limite, 0);
    }

    public List<RegistoRejeicaoView> listarRejeicoes(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            String motivo,
            int limite,
            int offset) {

        int lim = Math.max(1, Math.min(limite, 200));
        int off = Math.max(0, offset);
        return executarListarRejeicoes(autoridadeFiltro, dataInicio, dataFim, motivo, lim, off);
    }

    public List<RegistoRejeicaoView> listarRejeicoesParaExportacao(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            String motivo) {

        return executarListarRejeicoes(autoridadeFiltro, dataInicio, dataFim, motivo, 10000, 0);
    }

    private List<RegistoRejeicaoView> executarListarRejeicoes(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            String motivo,
            int lim,
            int off) {

        StringBuilder sql = new StringBuilder(
                """
                SELECT id_rejeicao, id_registo, id_lote, id_fonte, autoridade_id,
                       fase_falha, codigo_regra, campo_afetado,
                       motivo_tecnico, motivo_nao_tecnico,
                       origem_desconhecida, payload_original, data_hora_rejeicao
                FROM registos_rejeitados
                WHERE 1=1
                """
        );
        List<Object> params = new ArrayList<>();
        aplicarFiltrosRejeicao(sql, params, autoridadeFiltro, dataInicio, dataFim, motivo);
        sql.append(" ORDER BY data_hora_rejeicao DESC LIMIT ? OFFSET ?");
        params.add(lim);
        params.add(off);

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> mapRejeicao(rs), params.toArray());
    }

    public List<RejeicaoAgrupadaView> listarRejeicoesAgrupadas(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            String motivo,
            int limite) {

        int lim = Math.max(1, Math.min(limite, 200));
        StringBuilder sql = new StringBuilder(
                """
                SELECT autoridade_id,
                       codigo_regra,
                       MAX(fase_falha) AS fase_falha,
                       COALESCE(campo_afetado, '—') AS campo_afetado,
                       MAX(motivo_nao_tecnico) AS motivo_nao_tecnico,
                       COUNT(*) AS ocorrencias,
                       MAX(id_lote) AS exemplo_lote,
                       MAX(id_registo) AS exemplo_registo,
                       MAX(id_rejeicao) AS exemplo_rejeicao,
                       MAX(data_hora_rejeicao) AS ultima_ocorrencia
                FROM registos_rejeitados
                WHERE 1=1
                """
        );
        List<Object> params = new ArrayList<>();
        aplicarFiltrosRejeicao(sql, params, autoridadeFiltro, dataInicio, dataFim, motivo);
        sql.append(" GROUP BY autoridade_id, codigo_regra, COALESCE(campo_afetado, '—')");
        sql.append(" ORDER BY ocorrencias DESC, ultima_ocorrencia DESC LIMIT ?");
        params.add(lim);

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> {
            Timestamp ts = rs.getTimestamp("ultima_ocorrencia");
            return new RejeicaoAgrupadaView(
                    rs.getString("autoridade_id"),
                    rs.getString("codigo_regra"),
                    rs.getString("fase_falha"),
                    rs.getString("campo_afetado"),
                    normalizarMotivoPt(rs.getString("motivo_nao_tecnico")),
                    rs.getLong("ocorrencias"),
                    rs.getString("exemplo_lote"),
                    rs.getString("exemplo_registo"),
                    rs.getString("exemplo_rejeicao"),
                    ts != null ? ts.toInstant().toString() : ""
            );
        }, params.toArray());
    }

    public Optional<Instant> obterUltimaAtualizacao(String autoridadeFiltro) {
        try {
            Timestamp ts;
            if (autoridadeFiltro == null || autoridadeFiltro.isBlank()) {
                ts = jdbcTemplate.queryForObject(
                        """
                        SELECT MAX(ts) FROM (
                            SELECT MAX(timestamp_validacao) AS ts FROM registos_validos
                            UNION ALL
                            SELECT MAX(data_hora_rejeicao) AS ts FROM registos_rejeitados
                            UNION ALL
                            SELECT MAX(data_hora_rececao) AS ts FROM lotes_rececao
                        ) t
                        """,
                        Timestamp.class
                );
            } else {
                String aut = autoridadeFiltro.trim();
                ts = jdbcTemplate.queryForObject(
                        """
                        SELECT MAX(ts) FROM (
                            SELECT MAX(timestamp_validacao) AS ts FROM registos_validos WHERE UPPER(autoridade_id) = UPPER(?)
                            UNION ALL
                            SELECT MAX(data_hora_rejeicao) AS ts FROM registos_rejeitados WHERE UPPER(autoridade_id) = UPPER(?)
                            UNION ALL
                            SELECT MAX(data_hora_rececao) AS ts FROM lotes_rececao WHERE UPPER(autoridade_id) = UPPER(?)
                        ) t
                        """,
                        Timestamp.class,
                        aut, aut, aut
                );
            }
            return ts != null ? Optional.of(ts.toInstant()) : Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public Optional<RegistoRejeicaoView> procurarRejeicaoPorId(String idRejeicao) {
        var lista = jdbcTemplate.query(
                """
                SELECT id_rejeicao, id_registo, id_lote, id_fonte, autoridade_id,
                       fase_falha, codigo_regra, campo_afetado,
                       motivo_tecnico, motivo_nao_tecnico,
                       origem_desconhecida, payload_original, data_hora_rejeicao
                FROM registos_rejeitados
                WHERE id_rejeicao = ?
                """,
                (rs, rowNum) -> mapRejeicao(rs),
                idRejeicao
        );
        return lista.isEmpty() ? Optional.empty() : Optional.of(lista.get(0));
    }

    public Optional<RegistoAceiteDetalheView> procurarAceitePorId(String idRegisto) {
        var lista = jdbcTemplate.query(
                """
                SELECT v.id_registo, v.id_lote, v.id_fonte, v.autoridade_id, v.tipo_fluxo,
                       v.linha_id, v.viagem_id, v.paragem_id, v.hora_partida, v.hora_chegada,
                       v.id_veiculo, v.velocidade_kmh, v.atraso_segundos,
                       v.latitude, v.longitude, v.timestamp_evento, v.timestamp_validacao,
                       exp.estado_envio, exp.formato, exp.conjunto_id
                FROM registos_validos v
                LEFT JOIN LATERAL (
                    SELECT c.estado_envio, c.formato, c.conjunto_id
                    FROM conjuntos_exportacao c
                    WHERE EXISTS (
                        SELECT 1 FROM jsonb_array_elements_text(c.ids_registos) AS elem(id_reg)
                        WHERE elem.id_reg = v.id_registo
                    )
                    ORDER BY c.data_hora_criacao DESC
                    LIMIT 1
                ) exp ON TRUE
                WHERE v.id_registo = ?
                """,
                (rs, rowNum) -> {
                    Timestamp tsEv = rs.getTimestamp("timestamp_evento");
                    Timestamp tsVal = rs.getTimestamp("timestamp_validacao");
                    String tipoFluxo = rs.getString("tipo_fluxo");
                    String estadoNap = rs.getString("estado_envio");
                    String formatoNap = rs.getString("formato");
                    return new RegistoAceiteDetalheView(
                            rs.getString("id_registo"),
                            rs.getString("id_lote"),
                            rs.getString("id_fonte"),
                            rs.getString("autoridade_id"),
                            tipoFluxo,
                            rs.getString("linha_id"),
                            rs.getString("viagem_id"),
                            rs.getString("paragem_id"),
                            rs.getString("hora_partida"),
                            rs.getString("hora_chegada"),
                            rs.getString("id_veiculo"),
                            rs.getObject("velocidade_kmh") != null ? rs.getDouble("velocidade_kmh") : null,
                            rs.getObject("atraso_segundos") != null ? rs.getInt("atraso_segundos") : null,
                            rs.getDouble("latitude"),
                            rs.getDouble("longitude"),
                            tsEv != null ? tsEv.toInstant().toString() : "",
                            tsVal != null ? tsVal.toInstant().toString() : "",
                            estadoNap != null ? estadoNap : "EM_AGREGACAO",
                            formatoNap != null ? formatoNap : ("TEMPO_REAL".equalsIgnoreCase(tipoFluxo) ? "SIRI" : "NETEX"),
                            rs.getString("conjunto_id")
                    );
                },
                idRegisto
        );
        return lista.isEmpty() ? Optional.empty() : Optional.of(lista.get(0));
    }

    public List<RegistoAceiteView> listarAceites(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            int limite) {

        return listarAceites(autoridadeFiltro, dataInicio, dataFim, limite, 0);
    }

    public List<RegistoAceiteView> listarAceites(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            int limite,
            int offset) {

        int lim = Math.max(1, Math.min(limite, 200));
        int off = Math.max(0, offset);
        StringBuilder sql = new StringBuilder(
                """
                SELECT id_registo, id_lote, autoridade_id, tipo_fluxo, linha_id,
                       COALESCE(id_veiculo, viagem_id, '-') AS viagem_ou_veiculo,
                       latitude, longitude, timestamp_validacao
                FROM registos_validos
                WHERE estado_validacao = 'VALIDO'
                """
        );
        List<Object> params = new ArrayList<>();
        aplicarFiltrosAceite(sql, params, autoridadeFiltro, dataInicio, dataFim);
        sql.append(" ORDER BY timestamp_validacao DESC LIMIT ? OFFSET ?");
        params.add(lim);
        params.add(off);

        return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> {
            Timestamp ts = rs.getTimestamp("timestamp_validacao");
            return new RegistoAceiteView(
                    rs.getString("id_registo"),
                    rs.getString("id_lote"),
                    rs.getString("autoridade_id"),
                    rs.getString("tipo_fluxo"),
                    rs.getString("linha_id"),
                    rs.getString("viagem_ou_veiculo"),
                    rs.getDouble("latitude"),
                    rs.getDouble("longitude"),
                    ts != null ? ts.toInstant().toString() : ""
            );
        }, params.toArray());
    }

    public List<String> listarAutoridadesDisponiveis() {
        return jdbcTemplate.queryForList(
                """
                SELECT DISTINCT autoridade_id FROM (
                    SELECT autoridade_id FROM autoridades_transporte
                    UNION
                    SELECT autoridade_id FROM registos_validos
                    UNION
                    SELECT autoridade_id FROM registos_rejeitados
                ) t
                ORDER BY autoridade_id ASC
                """,
                String.class
        );
    }

    public List<String> listarCodigosRegraDisponiveis() {
        return jdbcTemplate.queryForList(
                """
                SELECT DISTINCT codigo_regra FROM (
                    SELECT codigo_regra FROM regras_validacao
                    UNION
                    SELECT codigo_regra FROM registos_rejeitados
                ) t
                ORDER BY codigo_regra ASC
                """,
                String.class
        );
    }

    public List<ResumoMotivoView> listarTopMotivosRejeicao(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim,
            String motivo,
            int limite) {

        return listarTopMotivosRejeicao(autoridadeFiltro, null, dataInicio, dataFim, motivo, limite);
    }

    public List<ResumoMotivoView> listarTopMotivosRejeicao(
            String autoridadeFiltro,
            Set<String> autoridadesIn,
            String dataInicio,
            String dataFim,
            String motivo,
            int limite) {

        int lim = Math.max(1, Math.min(limite, 10));
        StringBuilder sql = new StringBuilder(
                """
                SELECT codigo_regra, COUNT(*) AS total
                FROM registos_rejeitados
                WHERE 1=1
                """
        );
        List<Object> params = new ArrayList<>();
        aplicarFiltrosRejeicao(sql, params, autoridadeFiltro, dataInicio, dataFim, motivo);
        aplicarFiltroConjuntoAutoridades(sql, params, "autoridade_id", autoridadesIn);
        sql.append(" GROUP BY codigo_regra ORDER BY total DESC, codigo_regra ASC LIMIT ?");
        params.add(lim);

        List<Object[]> linhas = jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> new Object[]{rs.getString("codigo_regra"), rs.getLong("total")},
                params.toArray()
        );
        long soma = 0L;
        for (Object[] linha : linhas) {
            soma += (Long) linha[1];
        }
        long divisor = soma > 0 ? soma : 1L;

        List<ResumoMotivoView> resultado = new ArrayList<>(linhas.size());
        for (Object[] linha : linhas) {
            String codigo = (String) linha[0];
            long total = (Long) linha[1];
            double pct = Math.round((total * 1000.0) / divisor) / 10.0;
            resultado.add(new ResumoMotivoView(
                    codigo,
                    PainelWebController.formatarRotuloRegra(codigo),
                    total,
                    pct
            ));
        }
        return resultado;
    }

    public Iso19157Scorecard obterScorecardIso19157(
            String autoridadeFiltro,
            Set<String> autoridadesIn,
            String dataInicio,
            String dataFim) {

        long aceites = (autoridadesIn != null && !autoridadesIn.isEmpty() && (autoridadeFiltro == null || autoridadeFiltro.isBlank()))
                ? contarAceitesEmConjunto(autoridadesIn, dataInicio, dataFim)
                : contarAceites(autoridadeFiltro, dataInicio, dataFim);

        long rejeitadosTotal = (autoridadesIn != null && !autoridadesIn.isEmpty() && (autoridadeFiltro == null || autoridadeFiltro.isBlank()))
                ? contarRejeitadosEmConjunto(autoridadesIn, dataInicio, dataFim, null)
                : contarRejeitados(autoridadeFiltro, dataInicio, dataFim, null);

        long totalAvaliados = aceites + rejeitadosTotal;

        StringBuilder sql = new StringBuilder(
                "SELECT codigo_regra, COUNT(*) AS total FROM registos_rejeitados WHERE 1=1"
        );
        List<Object> params = new ArrayList<>();
        aplicarFiltrosRejeicao(sql, params, autoridadeFiltro, dataInicio, dataFim, null);
        if (autoridadeFiltro == null || autoridadeFiltro.isBlank()) {
            aplicarFiltroConjuntoAutoridades(sql, params, "autoridade_id", autoridadesIn);
        }
        sql.append(" GROUP BY codigo_regra");

        Map<String, Long> porRegra = new LinkedHashMap<>();
        jdbcTemplate.query(sql.toString(), rs -> {
            porRegra.put(rs.getString("codigo_regra"), rs.getLong("total"));
        }, params.toArray());

        long falhasCompletude = porRegra.getOrDefault("VAL-SIN-001", 0L) + porRegra.getOrDefault("VAL-SIN-004", 0L);
        long falhasFormato = porRegra.getOrDefault("VAL-SIN-003", 0L);
        long falhasLogica = porRegra.getOrDefault("VAL-SEM-001", 0L);
        long falhasPosicional = porRegra.getOrDefault("VAL-SEM-002", 0L);

        return new Iso19157Scorecard(
                Iso19157Scorecard.calcularTaxaDimensao(totalAvaliados, falhasCompletude),
                falhasCompletude,
                Iso19157Scorecard.calcularTaxaDimensao(totalAvaliados, falhasFormato),
                falhasFormato,
                Iso19157Scorecard.calcularTaxaDimensao(totalAvaliados, falhasLogica),
                falhasLogica,
                Iso19157Scorecard.calcularTaxaDimensao(totalAvaliados, falhasPosicional),
                falhasPosicional,
                totalAvaliados
        );
    }

    public ConjuntosNapResumo obterConjuntosNapResumo(String autoridadeFiltro, Set<String> autoridadesIn) {
        long netex = contarConjuntosPorFormato("NETEX", autoridadeFiltro, autoridadesIn);
        long siri = contarConjuntosPorFormato("SIRI", autoridadeFiltro, autoridadesIn);
        long pendentes = contarConjuntosRetry(autoridadeFiltro);
        return new ConjuntosNapResumo(netex + siri, netex, siri, pendentes);
    }

    private long contarConjuntosPorFormato(String formato, String autoridadeFiltro, Set<String> autoridadesIn) {
        if ((autoridadeFiltro == null || autoridadeFiltro.isBlank()) && (autoridadesIn == null || autoridadesIn.isEmpty())) {
            Long res = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM conjuntos_exportacao WHERE estado_envio = 'CONFIRMADO' AND UPPER(formato) = UPPER(?)",
                    Long.class,
                    formato
            );
            return res != null ? res : 0L;
        }
        StringBuilder sql = new StringBuilder(
                """
                SELECT COUNT(DISTINCT c.conjunto_id)
                FROM conjuntos_exportacao c
                JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                JOIN registos_validos v ON v.id_registo = elem.id_reg
                WHERE c.estado_envio = 'CONFIRMADO'
                  AND UPPER(c.formato) = UPPER(?)
                  AND v.estado_validacao = 'VALIDO'
                """
        );
        List<Object> params = new ArrayList<>();
        params.add(formato);
        if (autoridadeFiltro != null && !autoridadeFiltro.isBlank()) {
            sql.append(" AND UPPER(v.autoridade_id) = UPPER(?)");
            params.add(autoridadeFiltro.trim());
        } else {
            aplicarFiltroConjuntoAutoridades(sql, params, "v.autoridade_id", autoridadesIn);
        }
        Long res = jdbcTemplate.queryForObject(sql.toString(), Long.class, params.toArray());
        return res != null ? res : 0L;
    }

    private long contarAceitesEmConjunto(Set<String> autoridadesIn, String dataInicio, String dataFim) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM registos_validos WHERE estado_validacao = 'VALIDO'");
        List<Object> params = new ArrayList<>();
        aplicarFiltrosAceite(sql, params, null, dataInicio, dataFim);
        aplicarFiltroConjuntoAutoridades(sql, params, "autoridade_id", autoridadesIn);
        Long res = jdbcTemplate.queryForObject(sql.toString(), Long.class, params.toArray());
        return res != null ? res : 0L;
    }

    private long contarRejeitadosEmConjunto(Set<String> autoridadesIn, String dataInicio, String dataFim, String motivo) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM registos_rejeitados WHERE 1=1");
        List<Object> params = new ArrayList<>();
        aplicarFiltrosRejeicao(sql, params, null, dataInicio, dataFim, motivo);
        aplicarFiltroConjuntoAutoridades(sql, params, "autoridade_id", autoridadesIn);
        Long res = jdbcTemplate.queryForObject(sql.toString(), Long.class, params.toArray());
        return res != null ? res : 0L;
    }

    private long contarExportadosNapEmConjunto(Set<String> autoridadesIn) {
        StringBuilder sql = new StringBuilder(
                """
                SELECT COUNT(DISTINCT v.id_registo)
                FROM conjuntos_exportacao c
                JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                JOIN registos_validos v ON v.id_registo = elem.id_reg
                WHERE c.estado_envio = 'CONFIRMADO'
                  AND v.estado_validacao = 'VALIDO'
                """
        );
        List<Object> params = new ArrayList<>();
        aplicarFiltroConjuntoAutoridades(sql, params, "v.autoridade_id", autoridadesIn);
        Long res = jdbcTemplate.queryForObject(sql.toString(), Long.class, params.toArray());
        return res != null ? res : 0L;
    }

    private void aplicarFiltroConjuntoAutoridades(StringBuilder sql, List<Object> params, String coluna, Set<String> autoridadesIn) {
        if (autoridadesIn == null || autoridadesIn.isEmpty()) {
            return;
        }
        sql.append(" AND UPPER(").append(coluna).append(") IN (");
        boolean first = true;
        for (String aut : autoridadesIn) {
            if (!first) {
                sql.append(", ");
            }
            sql.append("?");
            params.add(aut.trim().toUpperCase(Locale.ROOT));
            first = false;
        }
        sql.append(")");
    }

    public List<ResumoAutoridadeView> listarResumoPorAutoridade(
            String autoridadeFiltro,
            String dataInicio,
            String dataFim) {

        Map<String, long[]> contadores = new LinkedHashMap<>();

        StringBuilder sqlAceites = new StringBuilder(
                "SELECT autoridade_id, COUNT(*) AS total FROM registos_validos WHERE estado_validacao = 'VALIDO'"
        );
        List<Object> paramsA = new ArrayList<>();
        aplicarFiltrosAceite(sqlAceites, paramsA, autoridadeFiltro, dataInicio, dataFim);
        sqlAceites.append(" GROUP BY autoridade_id");

        jdbcTemplate.query(sqlAceites.toString(), rs -> {
            String aut = rs.getString("autoridade_id");
            long total = rs.getLong("total");
            contadores.computeIfAbsent(aut, k -> new long[2])[0] = total;
        }, paramsA.toArray());

        StringBuilder sqlRej = new StringBuilder(
                "SELECT autoridade_id, COUNT(*) AS total FROM registos_rejeitados WHERE 1=1"
        );
        List<Object> paramsR = new ArrayList<>();
        aplicarFiltrosRejeicao(sqlRej, paramsR, autoridadeFiltro, dataInicio, dataFim, null);
        sqlRej.append(" GROUP BY autoridade_id");

        jdbcTemplate.query(sqlRej.toString(), rs -> {
            String aut = rs.getString("autoridade_id");
            long total = rs.getLong("total");
            contadores.computeIfAbsent(aut, k -> new long[2])[1] = total;
        }, paramsR.toArray());

        List<ResumoAutoridadeView> lista = new ArrayList<>(contadores.size());
        for (Map.Entry<String, long[]> entry : contadores.entrySet()) {
            long aceites = entry.getValue()[0];
            long rejeitados = entry.getValue()[1];
            long total = aceites + rejeitados;
            double taxa = ResumoQualidade.calcularTaxa(aceites, rejeitados);
            lista.add(new ResumoAutoridadeView(entry.getKey(), aceites, rejeitados, total, taxa));
        }

        // Ordenar por defeito pela pior taxa de validade primeiro (destaca entidades que precisam de ação)
        lista.sort(Comparator.comparingDouble(ResumoAutoridadeView::taxaValidade)
                .thenComparing(Comparator.comparingLong(ResumoAutoridadeView::totalRejeitados).reversed())
                .thenComparing(ResumoAutoridadeView::autoridadeId));
        return lista;
    }

    private long contarAceites(String autoridadeFiltro, String dataInicio, String dataFim) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM registos_validos WHERE estado_validacao = 'VALIDO'");
        List<Object> params = new ArrayList<>();
        aplicarFiltrosAceite(sql, params, autoridadeFiltro, dataInicio, dataFim);
        Long res = jdbcTemplate.queryForObject(sql.toString(), Long.class, params.toArray());
        return res != null ? res : 0L;
    }

    private long contarRejeitados(String autoridadeFiltro, String dataInicio, String dataFim, String motivo) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM registos_rejeitados WHERE 1=1");
        List<Object> params = new ArrayList<>();
        aplicarFiltrosRejeicao(sql, params, autoridadeFiltro, dataInicio, dataFim, motivo);
        Long res = jdbcTemplate.queryForObject(sql.toString(), Long.class, params.toArray());
        return res != null ? res : 0L;
    }

    private long contarExportadosNap(String autoridadeFiltro) {
        if (autoridadeFiltro == null || autoridadeFiltro.isBlank()) {
            Long res = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(DISTINCT v.id_registo)
                    FROM conjuntos_exportacao c
                    JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                    JOIN registos_validos v ON v.id_registo = elem.id_reg
                    WHERE c.estado_envio = 'CONFIRMADO'
                      AND v.estado_validacao = 'VALIDO'
                    """,
                    Long.class
            );
            return res != null ? res : 0L;
        }
        // Suporta conjuntos individuais e MULTIPLA (ex.: NeTEx que agrega varias autoridades)
        Long res = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(DISTINCT v.id_registo)
                FROM conjuntos_exportacao c
                JOIN LATERAL jsonb_array_elements_text(c.ids_registos) AS elem(id_reg) ON TRUE
                JOIN registos_validos v ON v.id_registo = elem.id_reg
                WHERE c.estado_envio = 'CONFIRMADO'
                  AND v.estado_validacao = 'VALIDO'
                  AND UPPER(v.autoridade_id) = UPPER(?)
                """,
                Long.class,
                autoridadeFiltro.trim()
        );
        return res != null ? res : 0L;
    }

    private long contarConjuntosRetry(String autoridadeFiltro) {
        if (autoridadeFiltro == null || autoridadeFiltro.isBlank()) {
            Long res = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM conjuntos_exportacao WHERE estado_envio IN ('PENDENTE', 'FALHA_RETRY')",
                    Long.class
            );
            return res != null ? res : 0L;
        }
        Long res = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM conjuntos_exportacao
                WHERE estado_envio IN ('PENDENTE', 'FALHA_RETRY')
                  AND (UPPER(autoridade_id) = UPPER(?) OR autoridade_id = 'MULTIPLA')
                """,
                Long.class,
                autoridadeFiltro.trim()
        );
        return res != null ? res : 0L;
    }

    private void aplicarFiltrosAceite(StringBuilder sql, List<Object> params, String autoridade, String dataInicio, String dataFim) {
        if (autoridade != null && !autoridade.isBlank()) {
            sql.append(" AND UPPER(autoridade_id) = UPPER(?)");
            params.add(autoridade.trim());
        }
        Timestamp inicio = parseInicioDia(dataInicio);
        if (inicio != null) {
            sql.append(" AND timestamp_validacao >= ?");
            params.add(inicio);
        }
        Timestamp fim = parseFimDia(dataFim);
        if (fim != null) {
            sql.append(" AND timestamp_validacao < ?");
            params.add(fim);
        }
    }

    private void aplicarFiltrosRejeicao(StringBuilder sql, List<Object> params, String autoridade, String dataInicio, String dataFim, String motivo) {
        if (autoridade != null && !autoridade.isBlank()) {
            sql.append(" AND UPPER(autoridade_id) = UPPER(?)");
            params.add(autoridade.trim());
        }
        Timestamp inicio = parseInicioDia(dataInicio);
        if (inicio != null) {
            sql.append(" AND data_hora_rejeicao >= ?");
            params.add(inicio);
        }
        Timestamp fim = parseFimDia(dataFim);
        if (fim != null) {
            sql.append(" AND data_hora_rejeicao < ?");
            params.add(fim);
        }
        if (motivo != null && !motivo.isBlank()) {
            sql.append(" AND (UPPER(codigo_regra) = UPPER(?) OR LOWER(motivo_nao_tecnico) LIKE LOWER(?))");
            params.add(motivo.trim());
            params.add("%" + motivo.trim() + "%");
        }
    }

    private Timestamp parseInicioDia(String data) {
        if (data == null || data.isBlank()) return null;
        try {
            return Timestamp.from(LocalDate.parse(data.trim()).atStartOfDay().toInstant(ZoneOffset.UTC));
        } catch (Exception e) {
            return null;
        }
    }

    private Timestamp parseFimDia(String data) {
        if (data == null || data.isBlank()) return null;
        try {
            return Timestamp.from(LocalDate.parse(data.trim()).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));
        } catch (Exception e) {
            return null;
        }
    }

    private RegistoRejeicaoView mapRejeicao(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp ts = rs.getTimestamp("data_hora_rejeicao");
        return new RegistoRejeicaoView(
                rs.getString("id_rejeicao"),
                rs.getString("id_registo"),
                rs.getString("id_lote"),
                rs.getString("id_fonte"),
                rs.getString("autoridade_id"),
                rs.getString("fase_falha"),
                rs.getString("codigo_regra"),
                rs.getString("campo_afetado"),
                rs.getString("motivo_tecnico"),
                normalizarMotivoPt(rs.getString("motivo_nao_tecnico")),
                rs.getBoolean("origem_desconhecida"),
                rs.getString("payload_original"),
                ts != null ? ts.toInstant().toString() : ""
        );
    }

    public static String normalizarMotivoPt(String texto) {
        if (texto == null || texto.isBlank()) {
            return texto;
        }
        return texto
                .replace("nao esta", "não está")
                .replace("nao possui", "não possui")
                .replace("Nao foi possivel", "Não foi possível")
                .replace("nao cumpriu", "não cumpriu")
                .replace("ilegivel", "ilegível")
                .replace("obrigatorios", "obrigatórios")
                .replace("e invalido", "é inválido")
                .replace("geograficas", "geográficas")
                .replace("geografica", "geográfica")
                .replace("validas", "válidas")
                .replace("valida", "válida")
                .replace("veiculo", "veículo")
                .replace("e anterior ou igual a hora", "é anterior ou igual à hora")
                .replace("estao fora da area", "estão fora da área")
                .replace("plausivel", "plausível")
                .replace("transporte publico", "transporte público")
                .replace("e incoerente face ao relogio de referencia", "é incoerente face ao relógio de referência");
    }
}

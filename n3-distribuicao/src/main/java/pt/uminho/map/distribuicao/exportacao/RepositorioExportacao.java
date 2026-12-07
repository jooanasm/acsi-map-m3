package pt.uminho.map.distribuicao.exportacao;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pt.uminho.map.distribuicao.model.ConjuntoExportacao;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Fila Persistente e Historico de Exportacao NAP ({O.3.0.4.d} -> tabela conjuntos_exportacao).
 * Dono unico de escrita: {O.3.0.1.c} Exportador NAP (conforme decisao M01).
 */
@Repository
public class RepositorioExportacao {

    private static final TypeReference<List<String>> LIST_STRING_TYPE = new TypeReference<>() {};

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public RepositorioExportacao(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void guardarOuAtualizar(ConjuntoExportacao c) throws Exception {
        String idsJson = objectMapper.writeValueAsString(c.idsRegistos() != null ? c.idsRegistos() : List.of());
        Timestamp tsCriacao = Timestamp.from(Instant.parse(c.timestampGeracao()));
        Timestamp tsConfirmacao = (c.timestampConfirmacao() != null && !c.timestampConfirmacao().isBlank())
                ? Timestamp.from(Instant.parse(c.timestampConfirmacao()))
                : null;

        jdbcTemplate.update(
                """
                INSERT INTO conjuntos_exportacao (
                    conjunto_id, autoridade_id, formato, tipo_fluxo, versao_schema,
                    total_registos, ids_registos, payload_formatado,
                    tentativas, estado_envio, ultimo_erro,
                    data_hora_criacao, data_hora_confirmacao
                ) VALUES (
                    ?, ?, ?, ?, ?,
                    ?, CAST(? AS jsonb), ?,
                    ?, ?, ?,
                    ?, ?
                )
                ON CONFLICT (conjunto_id) DO UPDATE SET
                    tentativas            = EXCLUDED.tentativas,
                    estado_envio          = EXCLUDED.estado_envio,
                    ultimo_erro           = EXCLUDED.ultimo_erro,
                    data_hora_confirmacao = COALESCE(EXCLUDED.data_hora_confirmacao, conjuntos_exportacao.data_hora_confirmacao)
                """,
                c.conjuntoId(), c.autoridadeId(), c.formato(), c.tipoFluxo(), c.versaoSchema(),
                c.totalRegistos(), idsJson, c.payloadFormatado(),
                c.tentativas(), c.estadoEnvio(), c.ultimoErro(),
                tsCriacao, tsConfirmacao
        );
    }

    public List<ConjuntoExportacao> listarPendentesRetry() {
        return jdbcTemplate.query(
                """
                SELECT conjunto_id, autoridade_id, formato, tipo_fluxo, versao_schema,
                       total_registos, ids_registos::text AS ids_registos, payload_formatado,
                       tentativas, estado_envio, ultimo_erro,
                       data_hora_criacao, data_hora_confirmacao
                FROM conjuntos_exportacao
                WHERE estado_envio IN ('PENDENTE', 'FALHA_RETRY')
                ORDER BY data_hora_criacao ASC
                """,
                (rs, rowNum) -> mapRow(rs)
        );
    }

    public List<ConjuntoExportacao> listarRecentes(int limite) {
        return jdbcTemplate.query(
                """
                SELECT conjunto_id, autoridade_id, formato, tipo_fluxo, versao_schema,
                       total_registos, ids_registos::text AS ids_registos, payload_formatado,
                       tentativas, estado_envio, ultimo_erro,
                       data_hora_criacao, data_hora_confirmacao
                FROM conjuntos_exportacao
                ORDER BY data_hora_criacao DESC
                LIMIT ?
                """,
                (rs, rowNum) -> mapRow(rs),
                limite
        );
    }

    public Map<String, Long> contarPorEstado() {
        var rows = jdbcTemplate.queryForList(
                "SELECT estado_envio, COUNT(*) AS total FROM conjuntos_exportacao GROUP BY estado_envio"
        );
        Map<String, Long> mapa = new java.util.LinkedHashMap<>();
        for (var row : rows) {
            mapa.put(String.valueOf(row.get("estado_envio")), ((Number) row.get("total")).longValue());
        }
        return mapa;
    }

    private ConjuntoExportacao mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        List<String> ids = List.of();
        try {
            String rawIds = rs.getString("ids_registos");
            if (rawIds != null && !rawIds.isBlank()) {
                ids = objectMapper.readValue(rawIds, LIST_STRING_TYPE);
            }
        } catch (Exception ignored) {
        }
        Timestamp tsCriacao = rs.getTimestamp("data_hora_criacao");
        Timestamp tsConf = rs.getTimestamp("data_hora_confirmacao");
        return new ConjuntoExportacao(
                rs.getString("conjunto_id"),
                rs.getString("autoridade_id"),
                rs.getString("formato"),
                rs.getString("tipo_fluxo"),
                rs.getString("versao_schema"),
                rs.getInt("total_registos"),
                ids,
                rs.getString("payload_formatado"),
                rs.getInt("tentativas"),
                rs.getString("estado_envio"),
                rs.getString("ultimo_erro"),
                tsCriacao != null ? tsCriacao.toInstant().toString() : Instant.now().toString(),
                tsConf != null ? tsConf.toInstant().toString() : null
        );
    }
}

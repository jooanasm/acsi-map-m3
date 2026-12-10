package pt.uminho.map.painel.painel;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;

/**
 * Repositorio de auditoria operacional (audit_log) do Painel de Qualidade.
 * Garante tambem a criacao idempotente da tabela e indices de desempenho no arranque.
 */
@Repository
public class RepositorioAuditoria {

    private static final Logger log = LoggerFactory.getLogger(RepositorioAuditoria.class);

    private final JdbcTemplate jdbcTemplate;

    public RepositorioAuditoria(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void inicializarEsquemaEIndices() {
        try {
            jdbcTemplate.execute(
                    """
                    CREATE TABLE IF NOT EXISTS audit_log (
                        id            BIGSERIAL    PRIMARY KEY,
                        timestamp_utc TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
                        utilizador    VARCHAR(160) NOT NULL,
                        acao          VARCHAR(48)  NOT NULL,
                        entidade      VARCHAR(128) NOT NULL,
                        detalhe       TEXT         NOT NULL
                    )
                    """
            );
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_audit_log_timestamp ON audit_log (timestamp_utc DESC)");
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_audit_log_entidade_ts ON audit_log (entidade, timestamp_utc DESC)");
            // Indices de desempenho nas tabelas principais (idempotentes em volumes existentes)
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_validos_estado_data ON registos_validos (estado_validacao, timestamp_validacao DESC)");
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_validos_lote ON registos_validos (id_lote)");
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_rejeitados_autoridade_regra_campo ON registos_rejeitados (autoridade_id, codigo_regra, campo_afetado)");
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_rejeitados_lote ON registos_rejeitados (id_lote)");
        } catch (Exception e) {
            log.warn("[N7-AUDITORIA] Aviso ao inicializar tabela/indices de auditoria: {}", e.getMessage());
        }
    }

    public void registar(String utilizador, String acao, String entidade, String detalhe) {
        try {
            jdbcTemplate.update(
                    "INSERT INTO audit_log (utilizador, acao, entidade, detalhe) VALUES (?, ?, ?, ?)",
                    truncar(utilizador, 160),
                    truncar(acao, 48),
                    truncar(entidade, 128),
                    detalhe != null ? detalhe : ""
            );
        } catch (Exception e) {
            log.debug("[N7-AUDITORIA] Falha ao registar evento {}: {}", acao, e.getMessage());
        }
    }

    public List<AuditLogEntry> listarRecentes(String autoridadeRestrita, String utilizadorRestrito, int limite) {
        int lim = Math.max(1, Math.min(limite, 200));
        try {
            if (autoridadeRestrita == null || autoridadeRestrita.isBlank()) {
                return jdbcTemplate.query(
                        """
                        SELECT id, timestamp_utc, utilizador, acao, entidade, detalhe
                        FROM audit_log
                        ORDER BY timestamp_utc DESC, id DESC
                        LIMIT ?
                        """,
                        (rs, rowNum) -> mapRow(rs),
                        lim
                );
            }
            return jdbcTemplate.query(
                    """
                    SELECT id, timestamp_utc, utilizador, acao, entidade, detalhe
                    FROM audit_log
                    WHERE UPPER(entidade) = UPPER(?) OR LOWER(utilizador) = LOWER(?)
                    ORDER BY timestamp_utc DESC, id DESC
                    LIMIT ?
                    """,
                    (rs, rowNum) -> mapRow(rs),
                    autoridadeRestrita.trim(),
                    utilizadorRestrito != null ? utilizadorRestrito.trim() : "",
                    lim
            );
        } catch (Exception e) {
            log.debug("[N7-AUDITORIA] Falha ao listar eventos: {}", e.getMessage());
            return List.of();
        }
    }

    private AuditLogEntry mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp ts = rs.getTimestamp("timestamp_utc");
        return new AuditLogEntry(
                rs.getLong("id"),
                ts != null ? ts.toInstant().toString() : "",
                rs.getString("utilizador"),
                rs.getString("acao"),
                rs.getString("entidade"),
                rs.getString("detalhe")
        );
    }

    private static String truncar(String s, int max) {
        if (s == null || s.isBlank()) {
            return "—";
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}

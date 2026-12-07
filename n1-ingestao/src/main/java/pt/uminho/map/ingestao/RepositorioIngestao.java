package pt.uminho.map.ingestao;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Acesso ao repositorio de rececao bruta ({O.1.0.3.d} -> lotes_rececao)
 * e leitura em cache do catalogo de fontes ({O.5.0.1.d} -> fontes_dados, DC6/RNF08).
 */
@Repository
public class RepositorioIngestao {

    private static final Logger log = LoggerFactory.getLogger(RepositorioIngestao.class);

    private final JdbcTemplate jdbcTemplate;
    private final Map<String, FonteConfig> cacheFontes = new ConcurrentHashMap<>();

    public RepositorioIngestao(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void carregarCacheFontes() {
        try {
            var lista = jdbcTemplate.query(
                    "SELECT id_fonte, autoridade_id, tipo_fluxo, formato_origem, ativa FROM fontes_dados",
                    (rs, rowNum) -> new FonteConfig(
                            rs.getString("id_fonte"),
                            rs.getString("autoridade_id"),
                            rs.getString("tipo_fluxo"),
                            rs.getString("formato_origem"),
                            rs.getBoolean("ativa")
                    )
            );
            Map<String, FonteConfig> novaCache = new ConcurrentHashMap<>();
            for (FonteConfig f : lista) {
                novaCache.put(f.idFonte().toUpperCase(Locale.ROOT), f);
            }
            cacheFontes.clear();
            cacheFontes.putAll(novaCache);
            log.info("[N1-INGESTAO] Cache de fontes recarregada com {} entradas: {}", cacheFontes.size(), cacheFontes.keySet());
        } catch (Exception e) {
            log.warn("[N1-INGESTAO] Nao foi possivel carregar fontes_dados da BD no arranque: {}", e.getMessage());
        }
    }

    public Optional<FonteConfig> procurarFonteAtiva(String idFonte) {
        if (idFonte == null || idFonte.isBlank()) {
            return Optional.empty();
        }
        String chave = idFonte.trim().toUpperCase(Locale.ROOT);
        FonteConfig cached = cacheFontes.get(chave);
        if (cached != null) {
            return cached.ativa() ? Optional.of(cached) : Optional.empty();
        }
        // Fallback de leitura direta da BD para suportar nova fonte inserida antes do evento Kafka (RNF08)
        try {
            var encontradas = jdbcTemplate.query(
                    "SELECT id_fonte, autoridade_id, tipo_fluxo, formato_origem, ativa FROM fontes_dados WHERE UPPER(id_fonte) = ?",
                    (rs, rowNum) -> new FonteConfig(
                            rs.getString("id_fonte"),
                            rs.getString("autoridade_id"),
                            rs.getString("tipo_fluxo"),
                            rs.getString("formato_origem"),
                            rs.getBoolean("ativa")
                    ),
                    chave
            );
            if (!encontradas.isEmpty()) {
                FonteConfig f = encontradas.get(0);
                cacheFontes.put(chave, f);
                return f.ativa() ? Optional.of(f) : Optional.empty();
            }
        } catch (Exception e) {
            log.warn("[N1-INGESTAO] Falha ao consultar fontes_dados para {}: {}", chave, e.getMessage());
        }
        return Optional.empty();
    }

    public Collection<FonteConfig> listarFontesEmCache() {
        return cacheFontes.values();
    }

    public boolean loteJaAceite(String idLote) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM lotes_rececao WHERE id_lote = ? AND estado_lote = 'ACEITE'",
                Integer.class,
                idLote
        );
        return count != null && count > 0;
    }

    public boolean registarLoteIdempotente(
            String idLote,
            String idFonte,
            String autoridadeId,
            String formatoRecebido,
            int totalRegistos,
            String estadoLote,
            String motivoRecusa) {

        int inseridos = jdbcTemplate.update(
                """
                INSERT INTO lotes_rececao (
                    id_lote, id_fonte, autoridade_id, formato_recebido,
                    total_registos_brutos, estado_lote, motivo_recusa
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id_lote) DO NOTHING
                """,
                idLote, idFonte, autoridadeId, formatoRecebido, totalRegistos, estadoLote, motivoRecusa
        );
        return inseridos > 0;
    }
}

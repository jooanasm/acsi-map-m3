package pt.uminho.map.distribuicao.consumidores;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pt.uminho.map.distribuicao.model.RegistoCanonico;

import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Suporte ao Distribuidor de Dados ({O.3.1.1.c} / INT-04):
 *  - Autentica consumidores externos por X-Consumer-Key contra consumidores_externos (REQ-SE02 / UC.3.1.1);
 *  - Disponibiliza os registos validos mais recentes (UC.3.1.2 / CS3 <= 5s).
 */
@Repository
public class RepositorioConsumidores {

    private static final Logger log = LoggerFactory.getLogger(RepositorioConsumidores.class);
    private static final int MAX_BUFFER_MEMORIA = 200;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Deque<RegistoCanonico> recentesEmMemoria = new ConcurrentLinkedDeque<>();

    public RepositorioConsumidores(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public Optional<String> autenticarConsumidor(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return Optional.empty();
        }
        var encontrados = jdbcTemplate.query(
                "SELECT consumidor_id FROM consumidores_externos WHERE api_key = ? AND ativo = TRUE",
                (rs, rowNum) -> rs.getString("consumidor_id"),
                apiKey.trim()
        );
        return encontrados.isEmpty() ? Optional.empty() : Optional.of(encontrados.get(0));
    }

    public void registarRecenteEmMemoria(RegistoCanonico registo) {
        if (registo == null || !"VALIDO".equalsIgnoreCase(registo.estadoValidacao())) {
            return;
        }
        recentesEmMemoria.addFirst(registo);
        while (recentesEmMemoria.size() > MAX_BUFFER_MEMORIA) {
            recentesEmMemoria.pollLast();
        }
    }

    public List<RegistoCanonico> obterDadosValidosMaisRecentes(
            String autoridadeId,
            String tipoFluxo,
            String linhaId,
            int limite) {

        int lim = Math.max(1, Math.min(limite, 500));
        StringBuilder sql = new StringBuilder(
                "SELECT payload_canonico::text AS payload FROM registos_validos WHERE estado_validacao = 'VALIDO'"
        );
        List<Object> params = new ArrayList<>();

        if (autoridadeId != null && !autoridadeId.isBlank()) {
            sql.append(" AND UPPER(autoridade_id) = UPPER(?)");
            params.add(autoridadeId.trim());
        }
        if (tipoFluxo != null && !tipoFluxo.isBlank()) {
            sql.append(" AND UPPER(tipo_fluxo) = UPPER(?)");
            params.add(tipoFluxo.trim());
        }
        if (linhaId != null && !linhaId.isBlank()) {
            sql.append(" AND UPPER(linha_id) = UPPER(?)");
            params.add(linhaId.trim());
        }
        sql.append(" ORDER BY timestamp_evento DESC LIMIT ?");
        params.add(lim);

        try {
            return jdbcTemplate.query(sql.toString(), (rs, rowNum) -> {
                try {
                    return objectMapper.readValue(rs.getString("payload"), RegistoCanonico.class);
                } catch (Exception e) {
                    throw new RuntimeException("Falha ao desserializar payload_canonico", e);
                }
            }, params.toArray());
        } catch (Exception e) {
            log.warn("[N3-INT04] Falha na consulta a registos_validos; a usar buffer em memoria: {}", e.getMessage());
            return recentesEmMemoria.stream()
                    .filter(r -> autoridadeId == null || autoridadeId.isBlank() || autoridadeId.equalsIgnoreCase(r.autoridadeId()))
                    .filter(r -> tipoFluxo == null || tipoFluxo.isBlank() || tipoFluxo.equalsIgnoreCase(r.tipoFluxo()))
                    .filter(r -> linhaId == null || linhaId.isBlank() || linhaId.equalsIgnoreCase(r.linhaId()))
                    .limit(lim)
                    .toList();
        }
    }
}

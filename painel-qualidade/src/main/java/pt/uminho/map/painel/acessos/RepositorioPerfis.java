package pt.uminho.map.painel.acessos;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Repositorio de Perfis e Permissoes ({O.4.0.1.d}).
 * Le da tabela PostgreSQL utilizadores com fallback para as contas iniciais de T25.
 */
@Repository
public class RepositorioPerfis {

    private static final Logger log = LoggerFactory.getLogger(RepositorioPerfis.class);

    private final JdbcTemplate jdbcTemplate;

    private final Map<String, Utilizador> utilizadoresFallback = Map.of(
            "braga@map.pt", new Utilizador("U-01", "Técnico Autoridade A (Braga)", "braga@map.pt", "braga123", "TECNICO_AT", "AT-BRAGA"),
            "autoridadeb@map.pt", new Utilizador("U-02", "Técnico Autoridade B", "autoridadeb@map.pt", "atb123", "TECNICO_AT", "AT-B"),
            "pentagono@map.pt", new Utilizador("U-03", "Técnico Pentágono Urbano", "pentagono@map.pt", "pentagono123", "TECNICO_PENTAGONO", "GLOBAL"),
            "admin@map.pt", new Utilizador("U-04", "Administrador MAP", "admin@map.pt", "admin123", "ADMIN", "GLOBAL")
    );

    private final Map<String, List<String>> permissoesPorPerfil = Map.of(
            "TECNICO_AT", List.of("PAINEL_LER_PROPRIA_AUTORIDADE"),
            "TECNICO_PENTAGONO", List.of("PAINEL_LER_GLOBAL"),
            "ADMIN", List.of("PAINEL_LER_GLOBAL", "ADMIN_CONFIGURAR_FONTES", "ADMIN_CONFIGURAR_REGRAS", "ADMIN_SIMULADOR")
    );

    public RepositorioPerfis() {
        this.jdbcTemplate = null;
    }

    @Autowired
    public RepositorioPerfis(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<Utilizador> procurarPorEmail(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        String normalizado = email.trim().toLowerCase();
        if (jdbcTemplate != null) {
            try {
                var lista = jdbcTemplate.query(
                        """
                        SELECT id_utilizador, nome, email, password_hash, perfil, autoridade_id
                        FROM utilizadores
                        WHERE LOWER(email) = ? AND ativo = TRUE
                        """,
                        (rs, rowNum) -> new Utilizador(
                                rs.getString("id_utilizador"),
                                normalizarNomePt(rs.getString("nome")),
                                rs.getString("email"),
                                rs.getString("password_hash"),
                                rs.getString("perfil"),
                                rs.getString("autoridade_id")
                        ),
                        normalizado
                );
                if (!lista.isEmpty()) {
                    return Optional.of(lista.get(0));
                }
            } catch (Exception e) {
                log.debug("[N7-ACESSOS] Fallback para contas em memoria: {}", e.getMessage());
            }
        }
        return Optional.ofNullable(utilizadoresFallback.get(normalizado));
    }

    public List<String> obterPermissoes(String perfil) {
        return permissoesPorPerfil.getOrDefault(perfil, List.of());
    }

    private String normalizarNomePt(String nome) {
        if (nome == null) {
            return null;
        }
        return nome
                .replace("Tecnico ", "Técnico ")
                .replace("Pentagono ", "Pentágono ");
    }
}

package pt.uminho.map.painel.acessos;

import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class RepositorioPerfis {

    private final Map<String, Utilizador> utilizadoresPorEmail = Map.of(
            "braga@map.pt", new Utilizador("U-01", "Tecnico Autoridade A (Braga)", "braga@map.pt", "braga123", "TECNICO_AT", "AT-BRAGA"),
            "autoridadeb@map.pt", new Utilizador("U-02", "Tecnico Autoridade B", "autoridadeb@map.pt", "atb123", "TECNICO_AT", "AT-B"),
            "pentagono@map.pt", new Utilizador("U-03", "Tecnico Pentagono Urbano", "pentagono@map.pt", "pentagono123", "TECNICO_PENTAGONO", "GLOBAL"),
            "admin@map.pt", new Utilizador("U-04", "Administrador MAP", "admin@map.pt", "admin123", "ADMIN", "GLOBAL")
    );

    private final Map<String, List<String>> permissoesPorPerfil = Map.of(
            "TECNICO_AT", List.of("PAINEL_LER_PROPRIA_AUTORIDADE"),
            "TECNICO_PENTAGONO", List.of("PAINEL_LER_GLOBAL"),
            "ADMIN", List.of("PAINEL_LER_GLOBAL", "ADMIN_CONFIGURAR_FONTES", "ADMIN_CONFIGURAR_REGRAS", "ADMIN_SIMULADOR")
    );

    public Optional<Utilizador> procurarPorEmail(String email) {
        if (email == null) return Optional.empty();
        return Optional.ofNullable(utilizadoresPorEmail.get(email.trim().toLowerCase()));
    }

    public List<String> obterPermissoes(String perfil) {
        return permissoesPorPerfil.getOrDefault(perfil, List.of());
    }
}
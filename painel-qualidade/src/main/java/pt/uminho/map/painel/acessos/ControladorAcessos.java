package pt.uminho.map.painel.acessos;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/acessos")
public class ControladorAcessos {

    private final RepositorioPerfis repositorioPerfis;
    private final Map<String, SessaoUtilizador> sessoesAtivas = new ConcurrentHashMap<>();

    public ControladorAcessos(RepositorioPerfis repositorioPerfis) {
        this.repositorioPerfis = repositorioPerfis;
    }

    public Optional<SessaoUtilizador> autenticar(String email, String password) {
        return repositorioPerfis.procurarPorEmail(email)
                .filter(u -> u.password().equals(password))
                .map(u -> {
                    String token = UUID.randomUUID().toString();
                    SessaoUtilizador sessao = new SessaoUtilizador(
                            token,
                            u.nome(),
                            u.perfil(),
                            u.autoridadeId(),
                            Instant.now().plus(8, ChronoUnit.HOURS)
                    );
                    sessoesAtivas.put(token, sessao);
                    return sessao;
                });
    }

    public boolean validarSessao(String token) {
        if (token == null || token.isBlank()) return false;
        SessaoUtilizador sessao = sessoesAtivas.get(token);
        if (sessao == null) return false;
        if (Instant.now().isAfter(sessao.expiraEm())) {
            sessoesAtivas.remove(token);
            return false;
        }
        return true;
    }

    public Optional<SessaoUtilizador> obterSessao(String token) {
        if (!validarSessao(token)) return Optional.empty();
        return Optional.ofNullable(sessoesAtivas.get(token));
    }

    public String obterAmbitoAutoridade(String token) {
        return obterSessao(token)
                .map(SessaoUtilizador::autoridadeId)
                .orElse(null);
    }

    public boolean podeAcederAutoridade(String token, String autoridadeAlvo) {
        String ambito = obterAmbitoAutoridade(token);
        if (ambito == null) return false;
        return "GLOBAL".equals(ambito) || ambito.equalsIgnoreCase(autoridadeAlvo);
    }

    public boolean temPermissao(String token, String permissao) {
        return obterSessao(token)
                .map(s -> repositorioPerfis.obterPermissoes(s.perfil()).contains(permissao))
                .orElse(false);
    }

    public boolean ehAdministrador(String token) {
        return obterSessao(token)
                .map(s -> "ADMIN".equalsIgnoreCase(s.perfil()))
                .orElse(false);
    }

    public void encerrarSessao(String token) {
        if (token != null) {
            sessoesAtivas.remove(token);
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> credenciais) {
        String email = credenciais.get("email");
        String password = credenciais.get("password");

        Optional<SessaoUtilizador> sessao = autenticar(email, password);
        if (sessao.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Credenciais invalidas"));
        }
        return ResponseEntity.ok(sessao.get());
    }

    @GetMapping("/sessao")
    public ResponseEntity<?> verificarSessao(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        Optional<SessaoUtilizador> sessao = obterSessao(token);
        if (sessao.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Sessao invalida ou expirada"));
        }
        return ResponseEntity.ok(Map.of(
                "sessao", sessao.get(),
                "permissoes", repositorioPerfis.obterPermissoes(sessao.get().perfil())
        ));
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        encerrarSessao(token);
        return ResponseEntity.ok(Map.of("mensagem", "Sessao encerrada"));
    }
}
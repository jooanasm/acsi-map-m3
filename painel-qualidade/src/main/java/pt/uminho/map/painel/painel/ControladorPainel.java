package pt.uminho.map.painel.painel;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.uminho.map.painel.acessos.ControladorAcessos;
import pt.uminho.map.painel.acessos.SessaoUtilizador;

import java.util.Map;
import java.util.Optional;

/**
 * Controlador do Painel ({O.4.0.2.c} / UC.4.0.2 e UC.4.0.3) - API REST.
 * Garante o isolamento territorial estrito por autoridade (RES-O02 / REQ-SE01).
 */
@RestController
@RequestMapping("/api/painel")
public class ControladorPainel {

    private final ControladorAcessos controladorAcessos;
    private final RepositorioPainel repositorioPainel;

    public ControladorPainel(ControladorAcessos controladorAcessos, RepositorioPainel repositorioPainel) {
        this.controladorAcessos = controladorAcessos;
        this.repositorioPainel = repositorioPainel;
    }

    /**
     * Regra central de isolamento territorial (RES-O02):
     *  - TECNICO_AT: ambito sempre forcado a propria autoridade, mesmo que peca outra no filtro.
     *  - TECNICO_PENTAGONO / ADMIN (GLOBAL): pode ver todas (null) ou filtrar por qualquer autoridade.
     */
    public String resolverAutoridadeEfetiva(SessaoUtilizador sessao, String autoridadeSolicitada) {
        if (!"GLOBAL".equalsIgnoreCase(sessao.autoridadeId())) {
            return sessao.autoridadeId();
        }
        return (autoridadeSolicitada != null && !autoridadeSolicitada.isBlank())
                ? autoridadeSolicitada.trim()
                : null;
    }

    @GetMapping("/resumo")
    public ResponseEntity<?> obterResumo(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestParam(name = "autoridade", required = false) String autoridade,
            @RequestParam(name = "dataInicio", required = false) String dataInicio,
            @RequestParam(name = "dataFim", required = false) String dataFim,
            @RequestParam(name = "motivo", required = false) String motivo) {

        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Autenticacao obrigatoria"));
        }

        String autoridadeEfetiva = resolverAutoridadeEfetiva(sessaoOpt.get(), autoridade);
        ResumoQualidade resumo = repositorioPainel.obterResumo(autoridadeEfetiva, dataInicio, dataFim, motivo);
        return ResponseEntity.ok(resumo);
    }

    @GetMapping("/rejeicoes")
    public ResponseEntity<?> listarRejeicoes(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestParam(name = "autoridade", required = false) String autoridade,
            @RequestParam(name = "dataInicio", required = false) String dataInicio,
            @RequestParam(name = "dataFim", required = false) String dataFim,
            @RequestParam(name = "motivo", required = false) String motivo,
            @RequestParam(name = "limite", defaultValue = "100") int limite) {

        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Autenticacao obrigatoria"));
        }

        String autoridadeEfetiva = resolverAutoridadeEfetiva(sessaoOpt.get(), autoridade);
        return ResponseEntity.ok(repositorioPainel.listarRejeicoes(autoridadeEfetiva, dataInicio, dataFim, motivo, limite));
    }

    @GetMapping("/rejeicoes/{idRejeicao}")
    public ResponseEntity<?> detalheRejeicao(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String idRejeicao) {

        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Autenticacao obrigatoria"));
        }

        Optional<RegistoRejeicaoView> rejOpt = repositorioPainel.procurarRejeicaoPorId(idRejeicao);
        if (rejOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("erro", "Rejeicao nao encontrada"));
        }

        RegistoRejeicaoView rej = rejOpt.get();
        if (!controladorAcessos.podeAcederAutoridade(token, rej.autoridadeId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("erro", "Sem permissao para consultar dados de outra autoridade (RES-O02)"));
        }
        return ResponseEntity.ok(rej);
    }

    @GetMapping("/aceites")
    public ResponseEntity<?> listarAceites(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestParam(name = "autoridade", required = false) String autoridade,
            @RequestParam(name = "dataInicio", required = false) String dataInicio,
            @RequestParam(name = "dataFim", required = false) String dataFim,
            @RequestParam(name = "limite", defaultValue = "100") int limite) {

        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Autenticacao obrigatoria"));
        }

        String autoridadeEfetiva = resolverAutoridadeEfetiva(sessaoOpt.get(), autoridade);
        return ResponseEntity.ok(repositorioPainel.listarAceites(autoridadeEfetiva, dataInicio, dataFim, limite));
    }
}

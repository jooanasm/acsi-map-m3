package pt.uminho.map.painel.painel;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import pt.uminho.map.painel.acessos.ControladorAcessos;
import pt.uminho.map.painel.acessos.SessaoUtilizador;

import java.util.List;
import java.util.Optional;

/**
 * Interface Web do Painel de Qualidade ({O.4.0.1.i} / INT-05 - MVC com Thymeleaf).
 */
@Controller
public class PainelWebController {

    private static final String SESSION_TOKEN_KEY = "MAP_AUTH_TOKEN";

    private final ControladorAcessos controladorAcessos;
    private final ControladorPainel controladorPainel;
    private final RepositorioPainel repositorioPainel;

    public PainelWebController(
            ControladorAcessos controladorAcessos,
            ControladorPainel controladorPainel,
            RepositorioPainel repositorioPainel) {
        this.controladorAcessos = controladorAcessos;
        this.controladorPainel = controladorPainel;
        this.repositorioPainel = repositorioPainel;
    }

    @GetMapping("/")
    public String raiz() {
        return "redirect:/painel";
    }

    @GetMapping("/login")
    public String paginaLogin(@RequestParam(name = "erro", required = false) String erro, Model model) {
        model.addAttribute("erro", erro != null);
        return "login";
    }

    @PostMapping("/login")
    public String processarLogin(
            @RequestParam String email,
            @RequestParam String password,
            HttpSession httpSession) {

        Optional<SessaoUtilizador> sessao = controladorAcessos.autenticar(email, password);
        if (sessao.isEmpty()) {
            return "redirect:/login?erro=1";
        }
        httpSession.setAttribute(SESSION_TOKEN_KEY, sessao.get().token());
        return "redirect:/painel";
    }

    @PostMapping("/logout")
    public String processarLogout(HttpSession httpSession) {
        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        controladorAcessos.encerrarSessao(token);
        httpSession.invalidate();
        return "redirect:/login";
    }

    @GetMapping("/painel")
    public String mostrarPainel(
            @RequestParam(name = "autoridade", required = false) String autoridade,
            @RequestParam(name = "estado", defaultValue = "TODOS") String estado,
            @RequestParam(name = "motivo", required = false) String motivo,
            @RequestParam(name = "dataInicio", required = false) String dataInicio,
            @RequestParam(name = "dataFim", required = false) String dataFim,
            HttpSession httpSession,
            Model model) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return "redirect:/login";
        }

        SessaoUtilizador sessao = sessaoOpt.get();
        boolean isGlobal = "GLOBAL".equalsIgnoreCase(sessao.autoridadeId());
        String autoridadeEfetiva = controladorPainel.resolverAutoridadeEfetiva(sessao, autoridade);

        ResumoQualidade resumo = repositorioPainel.obterResumo(autoridadeEfetiva, dataInicio, dataFim, motivo);
        List<RegistoRejeicaoView> rejeicoes = "ACEITES".equalsIgnoreCase(estado)
                ? List.of()
                : repositorioPainel.listarRejeicoes(autoridadeEfetiva, dataInicio, dataFim, motivo, 100);
        List<RegistoAceiteView> aceites = "REJEITADOS".equalsIgnoreCase(estado)
                ? List.of()
                : repositorioPainel.listarAceites(autoridadeEfetiva, dataInicio, dataFim, 100);

        model.addAttribute("sessao", sessao);
        model.addAttribute("isGlobal", isGlobal);
        model.addAttribute("resumo", resumo);
        model.addAttribute("rejeicoes", rejeicoes);
        model.addAttribute("aceites", aceites);
        model.addAttribute("autoridades", isGlobal ? repositorioPainel.listarAutoridadesDisponiveis() : List.of(sessao.autoridadeId()));
        model.addAttribute("codigosRegra", repositorioPainel.listarCodigosRegraDisponiveis());

        model.addAttribute("filtroAutoridade", autoridadeEfetiva != null ? autoridadeEfetiva : "");
        model.addAttribute("filtroEstado", estado);
        model.addAttribute("filtroMotivo", motivo != null ? motivo : "");
        model.addAttribute("filtroDataInicio", dataInicio != null ? dataInicio : "");
        model.addAttribute("filtroDataFim", dataFim != null ? dataFim : "");

        return "painel";
    }

    @GetMapping("/painel/rejeicoes/{idRejeicao}")
    public String detalheRejeicaoWeb(
            @PathVariable String idRejeicao,
            HttpSession httpSession,
            Model model) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return "redirect:/login";
        }

        Optional<RegistoRejeicaoView> rejOpt = repositorioPainel.procurarRejeicaoPorId(idRejeicao);
        if (rejOpt.isEmpty() || !controladorAcessos.podeAcederAutoridade(token, rejOpt.get().autoridadeId())) {
            return "redirect:/painel";
        }

        model.addAttribute("sessao", sessaoOpt.get());
        model.addAttribute("rejeicao", rejOpt.get());
        return "rejeicao-detalhe";
    }
}

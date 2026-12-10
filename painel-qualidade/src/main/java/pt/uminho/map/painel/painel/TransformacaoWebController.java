package pt.uminho.map.painel.painel;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.uminho.map.painel.acessos.ControladorAcessos;
import pt.uminho.map.painel.acessos.SessaoUtilizador;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Vista dedicada "Transformacao & Pipeline" (/painel/transformacao) para demonstrar ao vivo
 * o fluxo P1 -> P2 (Normalizacao, Validacao Sintatica, Validacao Semantica) -> P3 (NeTEx / SIRI).
 */
@Controller
public class TransformacaoWebController {

    private static final String SESSION_TOKEN_KEY = "MAP_AUTH_TOKEN";

    private final ControladorAcessos controladorAcessos;
    private final ControladorPainel controladorPainel;
    private final RepositorioPainel repositorioPainel;
    private final TransformacaoService transformacaoService;
    private final RepositorioAuditoria repositorioAuditoria;
    private final ObjectMapper objectMapper;

    public TransformacaoWebController(
            ControladorAcessos controladorAcessos,
            ControladorPainel controladorPainel,
            RepositorioPainel repositorioPainel,
            TransformacaoService transformacaoService,
            RepositorioAuditoria repositorioAuditoria,
            ObjectMapper objectMapper) {
        this.controladorAcessos = controladorAcessos;
        this.controladorPainel = controladorPainel;
        this.repositorioPainel = repositorioPainel;
        this.transformacaoService = transformacaoService;
        this.repositorioAuditoria = repositorioAuditoria;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/painel/transformacao")
    public String mostrarTransformacao(
            @RequestParam(name = "autoridade", required = false) String autoridade,
            @RequestParam(name = "registoId", required = false) String registoId,
            @RequestParam(name = "aba", required = false) Integer aba,
            HttpSession httpSession,
            Model model) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return "redirect:/login";
        }

        SessaoUtilizador sessao = sessaoOpt.get();
        boolean isGlobal = "GLOBAL".equalsIgnoreCase(sessao.autoridadeId());
        String autoridadeFiltro = "TODAS".equalsIgnoreCase(autoridade)
                ? controladorPainel.resolverAutoridadeEfetiva(sessao, null)
                : controladorPainel.resolverAutoridadeEfetiva(sessao, autoridade);

        PipelineMetricas metricas = transformacaoService.obterMetricasPipeline(autoridadeFiltro);
        List<RegistoTransformacaoView> registos = new ArrayList<>(
                transformacaoService.listarRegistosTransformacao(autoridadeFiltro, 36)
        );
        List<TransformacaoService.AmostraRealInfo> amostras = transformacaoService.listarAmostrasDisponiveis(isGlobal, sessao.autoridadeId());

        Integer autoOpenIndex = null;
        if (registoId != null && !registoId.isBlank()) {
            String alvo = registoId.trim();
            for (int i = 0; i < registos.size(); i++) {
                if (alvo.equals(registos.get(i).idRegisto())) {
                    autoOpenIndex = i;
                    break;
                }
            }
            if (autoOpenIndex == null) {
                Optional<RegistoTransformacaoView> especifico = transformacaoService.procurarRegistoPorId(alvo, autoridadeFiltro);
                if (especifico.isPresent()) {
                    // Verificar se o registo retornado ja existia por id_rejeicao (quando procurado por id_registo)
                    String idEncontrado = especifico.get().idRegisto();
                    for (int i = 0; i < registos.size(); i++) {
                        if (idEncontrado.equals(registos.get(i).idRegisto())) {
                            autoOpenIndex = i;
                            break;
                        }
                    }
                    if (autoOpenIndex == null) {
                        registos.add(0, especifico.get());
                        autoOpenIndex = 0;
                    }
                }
            }
        }

        RegistoTransformacaoView selecionado = null;
        if (!registos.isEmpty()) {
            selecionado = autoOpenIndex != null ? registos.get(autoOpenIndex) : registos.get(0);
        }

        String registosJson = "[]";
        try {
            registosJson = objectMapper.writeValueAsString(registos).replace("</", "<\\/");
        } catch (Exception ignored) {
        }

        int autoOpenPhase = (aba != null) ? Math.max(0, Math.min(3, aba - 1)) : 0;

        model.addAttribute("sessao", sessao);
        model.addAttribute("isGlobal", isGlobal);
        model.addAttribute("metricas", metricas);
        model.addAttribute("registos", registos);
        model.addAttribute("registosJson", registosJson);
        model.addAttribute("selecionado", selecionado);
        model.addAttribute("autoOpenIndex", autoOpenIndex);
        model.addAttribute("autoOpenPhase", autoOpenPhase);
        model.addAttribute("amostras", amostras);
        model.addAttribute("autoridades", isGlobal ? repositorioPainel.listarAutoridadesDisponiveis() : List.of(sessao.autoridadeId()));
        model.addAttribute("filtroAutoridade", autoridadeFiltro != null ? autoridadeFiltro : "");

        return "transformacao";
    }

    @PostMapping("/painel/transformacao/ingerir")
    public String ingerirAmostrasReais(
            @RequestParam(name = "autoridadeDemo", required = false) String autoridadeDemo,
            HttpSession httpSession,
            RedirectAttributes redirectAttributes) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return "redirect:/login";
        }

        SessaoUtilizador sessao = sessaoOpt.get();
        boolean isGlobal = "GLOBAL".equalsIgnoreCase(sessao.autoridadeId());

        TransformacaoService.ResultadoIngestaoDemo res = transformacaoService.ingerirAmostrasReais(
                autoridadeDemo, isGlobal, sessao.autoridadeId()
        );

        String entidadeAlvo = (autoridadeDemo != null && !autoridadeDemo.isBlank()) ? autoridadeDemo : (isGlobal ? "TODAS" : sessao.autoridadeId());
        repositorioAuditoria.registar(
                sessao.nome(),
                "INGESTAO_MAP",
                entidadeAlvo,
                res.mensagem()
        );

        redirectAttributes.addFlashAttribute("demoSucesso", res.sucesso());
        redirectAttributes.addFlashAttribute("demoMensagem", res.mensagem());

        if (isGlobal && autoridadeDemo != null && !autoridadeDemo.isBlank() && !"TODAS".equalsIgnoreCase(autoridadeDemo)) {
            return "redirect:/painel/transformacao?autoridade=" + autoridadeDemo;
        }
        return "redirect:/painel/transformacao";
    }
}

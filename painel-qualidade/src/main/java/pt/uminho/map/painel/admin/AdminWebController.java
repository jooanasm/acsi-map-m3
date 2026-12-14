package pt.uminho.map.painel.admin;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pt.uminho.map.painel.acessos.ControladorAcessos;
import pt.uminho.map.painel.acessos.SessaoUtilizador;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Interface Web de Administracao Dinamica (P5 - /painel/admin), reservada ao perfil ADMIN.
 * Reutiliza integralmente ControladorAdmin e RepositorioAdmin, garantindo auditoria em
 * auditoria_config ({O.5.0.3.d}) e propagacao Kafka em map.config.updated (RNF08).
 */
@Controller
@RequestMapping("/painel/admin")
public class AdminWebController {

    private static final String SESSION_TOKEN_KEY = "MAP_AUTH_TOKEN";

    private final ControladorAcessos controladorAcessos;
    private final ControladorAdmin controladorAdmin;
    private final RepositorioAdmin repositorioAdmin;

    public AdminWebController(
            ControladorAcessos controladorAcessos,
            ControladorAdmin controladorAdmin,
            RepositorioAdmin repositorioAdmin) {
        this.controladorAcessos = controladorAcessos;
        this.controladorAdmin = controladorAdmin;
        this.repositorioAdmin = repositorioAdmin;
    }

    @GetMapping
    public String paginaAdmin(HttpSession httpSession, Model model) {
        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return "redirect:/login";
        }
        if (!controladorAcessos.ehAdministrador(token)) {
            return "redirect:/painel";
        }

        model.addAttribute("sessao", sessaoOpt.get());
        model.addAttribute("fontes", repositorioAdmin.listarFontes());
        model.addAttribute("regras", repositorioAdmin.listarRegras());
        model.addAttribute("simulador", repositorioAdmin.obterConfigSimulador());
        model.addAttribute("auditoriaConfig", repositorioAdmin.listarAuditoria(20));
        return "admin";
    }

    @PostMapping("/regras/{codigoRegra}")
    public String atualizarRegra(
            @PathVariable String codigoRegra,
            @RequestParam(name = "ativa", required = false) Boolean ativa,
            @RequestParam(name = "parametrosJson", required = false) String parametrosJson,
            HttpSession httpSession,
            RedirectAttributes redirectAttributes) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        if (!controladorAcessos.ehAdministrador(token)) {
            return "redirect:/painel";
        }

        Map<String, Object> body = new LinkedHashMap<>();
        if (ativa != null) {
            body.put("ativa", ativa);
        }
        if (parametrosJson != null && !parametrosJson.isBlank()) {
            body.put("parametros", parametrosJson.trim());
        }

        ResponseEntity<?> resp = controladorAdmin.atualizarRegra(token, codigoRegra, body);
        adicionarFlash(redirectAttributes, resp,
                "Regra " + codigoRegra + " atualizada e propagada via Kafka (map.config.updated).");
        return "redirect:/painel/admin";
    }

    @PostMapping("/fontes")
    public String guardarFonte(
            @RequestParam String idFonte,
            @RequestParam(required = false) String nomeFonte,
            @RequestParam(required = false) String territorio,
            @RequestParam String formatoOrigem,
            @RequestParam(defaultValue = "ESTATICO") String tipoFluxo,
            @RequestParam(name = "ativa", defaultValue = "false") boolean ativa,
            HttpSession httpSession,
            RedirectAttributes redirectAttributes) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        if (!controladorAcessos.ehAdministrador(token)) {
            return "redirect:/painel";
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("idFonte", idFonte);
        body.put("autoridadeId", idFonte);
        if (nomeFonte != null && !nomeFonte.isBlank()) body.put("nomeFonte", nomeFonte);
        if (territorio != null && !territorio.isBlank()) body.put("territorio", territorio);
        body.put("formatoOrigem", formatoOrigem);
        body.put("conversorCodigo", formatoOrigem);
        body.put("tipoFluxo", tipoFluxo);
        body.put("ativa", ativa);

        ResponseEntity<?> resp = controladorAdmin.registarOuAtualizarFonte(token, body);
        adicionarFlash(redirectAttributes, resp,
                "Fonte " + idFonte.trim().toUpperCase() + " guardada e propagada sem reiniciar (RNF08).");
        return "redirect:/painel/admin";
    }

    @PostMapping("/simulador")
    public String guardarSimulador(
            @RequestParam int numVeiculos,
            @RequestParam int numRotas,
            @RequestParam int frequenciaEventosSeg,
            @RequestParam String cenarioAtivo,
            HttpSession httpSession,
            RedirectAttributes redirectAttributes) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        if (!controladorAcessos.ehAdministrador(token)) {
            return "redirect:/painel";
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("numVeiculos", numVeiculos);
        body.put("numRotas", numRotas);
        body.put("frequenciaEventosSeg", frequenciaEventosSeg);
        body.put("cenarioAtivo", cenarioAtivo);

        ResponseEntity<?> resp = controladorAdmin.atualizarConfigSimulador(token, body);
        adicionarFlash(redirectAttributes, resp,
                "Parâmetros do simulador guardados e registados em auditoria.");
        return "redirect:/painel/admin";
    }

    @PostMapping("/simulador/start")
    public String arrancarSimulador(HttpSession httpSession, RedirectAttributes redirectAttributes) {
        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        if (!controladorAcessos.ehAdministrador(token)) {
            return "redirect:/painel";
        }
        ResponseEntity<?> resp = controladorAdmin.arrancarSimulador(token);
        adicionarFlash(redirectAttributes, resp, "Simulador de eventos em tempo real iniciado (INT-02).");
        return "redirect:/painel/admin";
    }

    @PostMapping("/simulador/stop")
    public String pararSimulador(HttpSession httpSession, RedirectAttributes redirectAttributes) {
        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        if (!controladorAcessos.ehAdministrador(token)) {
            return "redirect:/painel";
        }
        ResponseEntity<?> resp = controladorAdmin.pararSimulador(token);
        adicionarFlash(redirectAttributes, resp, "Simulador de eventos em tempo real parado.");
        return "redirect:/painel/admin";
    }

    private void adicionarFlash(RedirectAttributes ra, ResponseEntity<?> resp, String msgSucesso) {
        if (resp.getStatusCode().is2xxSuccessful()) {
            ra.addFlashAttribute("adminSucesso", true);
            ra.addFlashAttribute("adminMensagem", msgSucesso);
        } else {
            String erro = "Não foi possível concluir a operação.";
            if (resp.getBody() instanceof Map<?, ?> map && map.get("erro") != null) {
                erro = String.valueOf(map.get("erro"));
            }
            ra.addFlashAttribute("adminSucesso", false);
            ra.addFlashAttribute("adminMensagem", erro);
        }
    }
}

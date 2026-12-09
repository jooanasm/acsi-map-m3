package pt.uminho.map.painel.painel;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import pt.uminho.map.painel.acessos.ControladorAcessos;
import pt.uminho.map.painel.acessos.SessaoUtilizador;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Interface Web do Painel de Qualidade ({O.4.0.1.i} / INT-05 - MVC com Thymeleaf).
 */
@Controller
public class PainelWebController {

    private static final String SESSION_TOKEN_KEY = "MAP_AUTH_TOKEN";

    private static final Map<String, String> DESCRICOES_REGRAS = Map.ofEntries(
            Map.entry("REC-001", "Entidade não registada"),
            Map.entry("REC-002", "Lote vazio ou ilegível"),
            Map.entry("NORM-001", "Formato sem conversor configurado"),
            Map.entry("NORM-002", "Estrutura do registo inválida"),
            Map.entry("VAL-SIN-001", "Linha ou rota em falta"),
            Map.entry("VAL-SIN-002", "Viagem ou paragem em falta"),
            Map.entry("VAL-SIN-003", "Formato de hora inválido"),
            Map.entry("VAL-SIN-004", "Coordenadas geográficas em falta"),
            Map.entry("VAL-SIN-005", "Veículo ou velocidade em falta"),
            Map.entry("VAL-SEM-001", "Hora de chegada inválida"),
            Map.entry("VAL-SEM-002", "Coordenadas fora do Minho"),
            Map.entry("VAL-SEM-003", "Velocidade acima do limite"),
            Map.entry("VAL-SEM-004", "Data/hora do evento incoerente")
    );

    private static final Map<String, String> NOMES_ENTIDADES = Map.ofEntries(
            Map.entry("AT-BRAGA", "Braga (TUB)"),
            Map.entry("AT-BARCELOS", "Barcelos (TUBA)"),
            Map.entry("AT-FAMALICAO", "Famalicão (MobiAve)"),
            Map.entry("AT-GUIMARAES", "Guimarães (Guimabus)"),
            Map.entry("AT-CIM-AVE", "CIM Ave"),
            Map.entry("AT-CIM-CAVADO", "CIM Cávado"),
            Map.entry("SIMULADOR", "Simulador Tempo Real"),
            Map.entry("AT-B", "Autoridade B (Teste)"),
            Map.entry("DESCONHECIDA", "Entidade Não Registada")
    );

    private static final Set<String> ENTIDADES_REAIS_MAP = Set.of(
            "AT-BRAGA",
            "AT-BARCELOS",
            "AT-FAMALICAO",
            "AT-GUIMARAES",
            "AT-CIM-AVE",
            "AT-CIM-CAVADO"
    );

    private static final ZoneId ZONA_LISBOA = ZoneId.of("Europe/Lisbon");
    private static final DateTimeFormatter FMT_HORA = DateTimeFormatter.ofPattern("HH:mm").withZone(ZONA_LISBOA);
    private static final DateTimeFormatter FMT_DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZONA_LISBOA);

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
            @RequestParam(name = "vista", required = false) String vista,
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

        List<String> codigosRegra = repositorioPainel.listarCodigosRegraDisponiveis();
        Map<String, String> rotulosRegras = new LinkedHashMap<>();
        for (String cod : codigosRegra) {
            rotulosRegras.put(cod, formatarRotuloRegra(cod));
        }
        List<ResumoMotivoView> topMotivos = repositorioPainel.listarTopMotivosRejeicao(
                autoridadeEfetiva, dataInicio, dataFim, motivo, 6
        );
        List<ResumoAutoridadeView> resumoAutoridades = repositorioPainel.listarResumoPorAutoridade(
                autoridadeEfetiva, dataInicio, dataFim
        );
        List<ResumoAutoridadeView> resumoAutoridadesReais = new ArrayList<>();
        List<ResumoAutoridadeView> resumoAutoridadesSimulacao = new ArrayList<>();
        for (ResumoAutoridadeView item : resumoAutoridades) {
            String cod = item.autoridadeId() != null ? item.autoridadeId().trim().toUpperCase(Locale.ROOT) : "";
            if (ENTIDADES_REAIS_MAP.contains(cod)) {
                resumoAutoridadesReais.add(item);
            } else {
                resumoAutoridadesSimulacao.add(item);
            }
        }

        Instant ultimaAtualizacao = repositorioPainel.obterUltimaAtualizacao(autoridadeEfetiva)
                .orElseGet(Instant::now);
        String horaAtualizacao = FMT_HORA.format(ultimaAtualizacao);
        String dataHoraAtualizacao = FMT_DATA_HORA.format(ultimaAtualizacao);

        boolean temFiltrosAtivos = (autoridade != null && !autoridade.isBlank())
                || (motivo != null && !motivo.isBlank())
                || (dataInicio != null && !dataInicio.isBlank())
                || (dataFim != null && !dataFim.isBlank())
                || !"TODOS".equalsIgnoreCase(estado);

        String vistaAtiva;
        if ("rejeitados".equalsIgnoreCase(vista)) {
            vistaAtiva = "ACEITES".equalsIgnoreCase(estado) ? "aceites" : "rejeitados";
        } else if ("aceites".equalsIgnoreCase(vista)) {
            vistaAtiva = "REJEITADOS".equalsIgnoreCase(estado) ? "rejeitados" : "aceites";
        } else if ("resumo".equalsIgnoreCase(vista)) {
            vistaAtiva = "resumo";
        } else if (temFiltrosAtivos) {
            vistaAtiva = "ACEITES".equalsIgnoreCase(estado) ? "aceites" : "rejeitados";
        } else {
            vistaAtiva = "resumo";
        }

        model.addAttribute("sessao", sessao);
        model.addAttribute("isGlobal", isGlobal);
        model.addAttribute("resumo", resumo);
        model.addAttribute("rejeicoes", rejeicoes);
        model.addAttribute("aceites", aceites);
        model.addAttribute("topMotivos", topMotivos);
        model.addAttribute("resumoAutoridades", resumoAutoridades);
        model.addAttribute("resumoAutoridadesReais", resumoAutoridadesReais);
        model.addAttribute("resumoAutoridadesSimulacao", resumoAutoridadesSimulacao);
        model.addAttribute("horaAtualizacao", horaAtualizacao);
        model.addAttribute("dataHoraAtualizacao", dataHoraAtualizacao);
        model.addAttribute("nomesEntidades", NOMES_ENTIDADES);
        model.addAttribute("vistaAtiva", vistaAtiva);
        model.addAttribute("autoridades", isGlobal ? repositorioPainel.listarAutoridadesDisponiveis() : List.of(sessao.autoridadeId()));
        model.addAttribute("codigosRegra", codigosRegra);
        model.addAttribute("rotulosRegras", rotulosRegras);

        model.addAttribute("filtroAutoridade", autoridadeEfetiva != null ? autoridadeEfetiva : "");
        model.addAttribute("filtroEstado", estado);
        model.addAttribute("filtroMotivo", motivo != null ? motivo : "");
        model.addAttribute("filtroDataInicio", dataInicio != null ? dataInicio : "");
        model.addAttribute("filtroDataFim", dataFim != null ? dataFim : "");

        return "painel";
    }

    @GetMapping("/painel/rejeicoes/exportar")
    public ResponseEntity<byte[]> exportarRejeicoesCsv(
            @RequestParam(name = "autoridade", required = false) String autoridade,
            @RequestParam(name = "motivo", required = false) String motivo,
            @RequestParam(name = "dataInicio", required = false) String dataInicio,
            @RequestParam(name = "dataFim", required = false) String dataFim,
            HttpSession httpSession) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .header(HttpHeaders.LOCATION, "/login")
                    .build();
        }

        SessaoUtilizador sessao = sessaoOpt.get();
        String autoridadeEfetiva = controladorPainel.resolverAutoridadeEfetiva(sessao, autoridade);
        List<RegistoRejeicaoView> lista = repositorioPainel.listarRejeicoesParaExportacao(
                autoridadeEfetiva, dataInicio, dataFim, motivo
        );

        StringBuilder csv = new StringBuilder();
        csv.append("data_hora,autoridade,lote,id_registo,codigo_regra,fase,campo_afetado,motivo\n");
        for (RegistoRejeicaoView r : lista) {
            csv.append(escaparCsv(r.dataHoraRejeicao())).append(',')
                    .append(escaparCsv(r.autoridadeId())).append(',')
                    .append(escaparCsv(r.idLote())).append(',')
                    .append(escaparCsv(r.idRegisto() != null ? r.idRegisto() : "")).append(',')
                    .append(escaparCsv(r.codigoRegra())).append(',')
                    .append(escaparCsv(r.faseFalha())).append(',')
                    .append(escaparCsv(r.campoAfetado() != null ? r.campoAfetado() : "")).append(',')
                    .append(escaparCsv(r.motivoNaoTecnico()))
                    .append('\n');
        }

        byte[] bytes = csv.toString().getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rejeicoes-map.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(bytes);
    }

    private static String escaparCsv(String valor) {
        if (valor == null) {
            return "";
        }
        boolean precisaAspas = valor.contains(",") || valor.contains("\"")
                || valor.contains("\n") || valor.contains("\r");
        if (!precisaAspas) {
            return valor;
        }
        return "\"" + valor.replace("\"", "\"\"") + "\"";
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

    @GetMapping("/painel/aceites/{idRegisto}")
    public String detalheAceiteWeb(
            @PathVariable String idRegisto,
            HttpSession httpSession,
            Model model) {

        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return "redirect:/login";
        }

        Optional<RegistoAceiteDetalheView> aceiteOpt = repositorioPainel.procurarAceitePorId(idRegisto);
        if (aceiteOpt.isEmpty() || !controladorAcessos.podeAcederAutoridade(token, aceiteOpt.get().autoridadeId())) {
            return "redirect:/painel#aceites";
        }

        model.addAttribute("sessao", sessaoOpt.get());
        model.addAttribute("aceite", aceiteOpt.get());
        model.addAttribute("nomesEntidades", NOMES_ENTIDADES);
        return "aceite-detalhe";
    }

    public static String formatarRotuloRegra(String codigoRegra) {
        if (codigoRegra == null) {
            return "";
        }
        String descricao = DESCRICOES_REGRAS.get(codigoRegra);
        return descricao != null ? descricao + " (" + codigoRegra + ")" : codigoRegra;
    }
}

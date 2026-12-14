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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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

    static String nomeEntidade(String codigo) {
        if (codigo == null || codigo.isBlank()) {
            return "—";
        }
        if ("GLOBAL".equalsIgnoreCase(codigo)) {
            return "Global";
        }
        if ("TODAS".equalsIgnoreCase(codigo)) {
            return "Todas as Entidades";
        }
        return NOMES_ENTIDADES.getOrDefault(codigo, codigo);
    }

    public static final Set<String> ENTIDADES_REAIS_MAP = Set.of(
            "AT-BRAGA",
            "AT-BARCELOS",
            "AT-FAMALICAO",
            "AT-GUIMARAES",
            "AT-CIM-AVE",
            "AT-CIM-CAVADO"
    );

    private static final DateTimeFormatter FMT_PT_MIN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter FMT_PT_SEG = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZoneOffset.UTC);

    private final ControladorAcessos controladorAcessos;
    private final ControladorPainel controladorPainel;
    private final RepositorioPainel repositorioPainel;
    private final RepositorioAuditoria repositorioAuditoria;

    public PainelWebController(
            ControladorAcessos controladorAcessos,
            ControladorPainel controladorPainel,
            RepositorioPainel repositorioPainel,
            RepositorioAuditoria repositorioAuditoria) {
        this.controladorAcessos = controladorAcessos;
        this.controladorPainel = controladorPainel;
        this.repositorioPainel = repositorioPainel;
        this.repositorioAuditoria = repositorioAuditoria;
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
        repositorioAuditoria.registar(
                sessao.get().nome(),
                "LOGIN",
                sessao.get().autoridadeId(),
                "Sessão iniciada no Painel de Qualidade (" + sessao.get().perfil() + ")."
        );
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
            @RequestParam(name = "ambito", required = false) String ambito,
            HttpSession httpSession,
            Model model) {

        return renderizarPainel(autoridade, estado, motivo, dataInicio, dataFim, vista, ambito, httpSession, model);
    }

    @GetMapping("/painel/rejeitados")
    public String mostrarRejeitados(
            @RequestParam(name = "autoridade", required = false) String autoridade,
            @RequestParam(name = "estado", defaultValue = "TODOS") String estado,
            @RequestParam(name = "motivo", required = false) String motivo,
            @RequestParam(name = "dataInicio", required = false) String dataInicio,
            @RequestParam(name = "dataFim", required = false) String dataFim,
            HttpSession httpSession,
            Model model) {

        return renderizarPainel(autoridade, estado, motivo, dataInicio, dataFim, "rejeitados", null, httpSession, model);
    }

    @GetMapping("/painel/aceites")
    public String mostrarAceites(
            @RequestParam(name = "autoridade", required = false) String autoridade,
            @RequestParam(name = "estado", defaultValue = "TODOS") String estado,
            @RequestParam(name = "motivo", required = false) String motivo,
            @RequestParam(name = "dataInicio", required = false) String dataInicio,
            @RequestParam(name = "dataFim", required = false) String dataFim,
            HttpSession httpSession,
            Model model) {

        return renderizarPainel(autoridade, estado, motivo, dataInicio, dataFim, "aceites", null, httpSession, model);
    }

    private String renderizarPainel(
            String autoridade,
            String estado,
            String motivo,
            String dataInicio,
            String dataFim,
            String vista,
            String ambito,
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

        // Âmbito por defeito no Resumo de Qualidade para utilizadores globais: "reais" (Entidades Reais do MAP)
        String ambitoAtivo = (!isGlobal || autoridadeEfetiva != null)
                ? "todos"
                : ("todos".equalsIgnoreCase(ambito) ? "todos" : "reais");
        Set<String> filtroConjuntoDashboard = ("reais".equals(ambitoAtivo) && isGlobal && autoridadeEfetiva == null)
                ? ENTIDADES_REAIS_MAP
                : null;

        ResumoQualidade resumoGlobal = repositorioPainel.obterResumo(autoridadeEfetiva, dataInicio, dataFim, motivo);
        ResumoQualidade resumoReais = (isGlobal && autoridadeEfetiva == null)
                ? repositorioPainel.obterResumoParaAutoridades(ENTIDADES_REAIS_MAP, dataInicio, dataFim, motivo)
                : resumoGlobal;
        ResumoQualidade resumoDashboard = (filtroConjuntoDashboard != null) ? resumoReais : resumoGlobal;

        ConjuntosNapResumo conjuntosNap = repositorioPainel.obterConjuntosNapResumo(autoridadeEfetiva, filtroConjuntoDashboard);
        Iso19157Scorecard scorecard = repositorioPainel.obterScorecardIso19157(
                autoridadeEfetiva, filtroConjuntoDashboard, dataInicio, dataFim
        );

        List<RegistoRejeicaoView> rejeicoes = "ACEITES".equalsIgnoreCase(estado)
                ? List.of()
                : repositorioPainel.listarRejeicoes(autoridadeEfetiva, dataInicio, dataFim, motivo, 100, 0);
        List<RejeicaoAgrupadaView> rejeicoesAgrupadas = "ACEITES".equalsIgnoreCase(estado)
                ? List.of()
                : repositorioPainel.listarRejeicoesAgrupadas(autoridadeEfetiva, dataInicio, dataFim, motivo, 100);
        List<RegistoAceiteView> aceites = "REJEITADOS".equalsIgnoreCase(estado)
                ? List.of()
                : repositorioPainel.listarAceites(autoridadeEfetiva, dataInicio, dataFim, 100, 0);

        List<String> codigosRegra = repositorioPainel.listarCodigosRegraDisponiveis();
        Map<String, String> rotulosRegras = new LinkedHashMap<>();
        for (String cod : codigosRegra) {
            rotulosRegras.put(cod, formatarRotuloRegra(cod));
        }
        List<ResumoMotivoView> topMotivos = repositorioPainel.listarTopMotivosRejeicao(
                autoridadeEfetiva, filtroConjuntoDashboard, dataInicio, dataFim, motivo, 6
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

        Instant ultimaIngestao = repositorioPainel.obterUltimaAtualizacao(autoridadeEfetiva)
                .orElseGet(Instant::now);
        String ultimaIngestaoUtc = FMT_PT_MIN.format(ultimaIngestao) + " UTC";
        String tempoRelativo = formatarTempoRelativo(ultimaIngestao, Instant.now());

        model.addAttribute("sessao", sessao);
        model.addAttribute("isGlobal", isGlobal);
        model.addAttribute("resumo", resumoDashboard);
        model.addAttribute("resumoGlobal", resumoGlobal);
        model.addAttribute("resumoReais", resumoReais);
        model.addAttribute("ambitoAtivo", ambitoAtivo);
        model.addAttribute("conjuntosNap", conjuntosNap);
        model.addAttribute("scorecard", scorecard);
        model.addAttribute("rejeicoes", rejeicoes);
        model.addAttribute("rejeicoesAgrupadas", rejeicoesAgrupadas);
        model.addAttribute("aceites", aceites);
        model.addAttribute("topMotivos", topMotivos);
        model.addAttribute("resumoAutoridades", resumoAutoridades);
        model.addAttribute("resumoAutoridadesReais", resumoAutoridadesReais);
        model.addAttribute("resumoAutoridadesSimulacao", resumoAutoridadesSimulacao);
        model.addAttribute("ultimaIngestaoUtc", ultimaIngestaoUtc);
        model.addAttribute("tempoRelativo", tempoRelativo);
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

    @GetMapping("/painel/auditoria")
    public String mostrarAuditoria(HttpSession httpSession, Model model) {
        String token = (String) httpSession.getAttribute(SESSION_TOKEN_KEY);
        Optional<SessaoUtilizador> sessaoOpt = controladorAcessos.obterSessao(token);
        if (sessaoOpt.isEmpty()) {
            return "redirect:/login";
        }
        SessaoUtilizador sessao = sessaoOpt.get();
        boolean isGlobal = "GLOBAL".equalsIgnoreCase(sessao.autoridadeId());
        List<AuditLogEntry> eventos = repositorioAuditoria.listarRecentes(
                isGlobal ? null : sessao.autoridadeId(),
                sessao.nome(),
                100
        );

        model.addAttribute("sessao", sessao);
        model.addAttribute("isGlobal", isGlobal);
        model.addAttribute("eventos", eventos);
        return "auditoria";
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

        repositorioAuditoria.registar(
                sessao.nome(),
                "EXPORTACAO_CSV",
                autoridadeEfetiva != null ? autoridadeEfetiva : "GLOBAL",
                "Exportação de " + lista.size() + " registo(s) rejeitado(s) para rejeicoes-map.csv."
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
            return "redirect:/painel/rejeitados";
        }

        RegistoRejeicaoView rej = rejOpt.get();
        repositorioAuditoria.registar(
                sessaoOpt.get().nome(),
                "CONSULTA_DETALHE",
                rej.autoridadeId(),
                "Consulta do detalhe da rejeição " + encurtarId(rej.idRejeicao()) + " (" + rej.codigoRegra() + ")."
        );

        model.addAttribute("sessao", sessaoOpt.get());
        model.addAttribute("rejeicao", rej);
        model.addAttribute("nomesEntidades", NOMES_ENTIDADES);
        model.addAttribute("entidadeFormatada", formatarEntidadeFonte(rej.autoridadeId(), rej.idFonte()));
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
            return "redirect:/painel/aceites";
        }

        RegistoAceiteDetalheView aceite = aceiteOpt.get();
        repositorioAuditoria.registar(
                sessaoOpt.get().nome(),
                "CONSULTA_DETALHE",
                aceite.autoridadeId(),
                "Consulta do detalhe do registo aceite " + encurtarId(aceite.idRegisto()) + " (linha " + aceite.linhaId() + ")."
        );

        model.addAttribute("sessao", sessaoOpt.get());
        model.addAttribute("aceite", aceite);
        model.addAttribute("nomesEntidades", NOMES_ENTIDADES);
        model.addAttribute("entidadeFormatada", formatarEntidadeFonte(aceite.autoridadeId(), aceite.idFonte()));
        return "aceite-detalhe";
    }

    public static String formatarRotuloRegra(String codigoRegra) {
        if (codigoRegra == null) {
            return "";
        }
        String descricao = DESCRICOES_REGRAS.get(codigoRegra);
        return descricao != null ? descricao + " (" + codigoRegra + ")" : codigoRegra;
    }

    public static String formatarEntidadeFonte(String autoridadeId, String idFonte) {
        String aut = autoridadeId != null ? autoridadeId.trim() : "";
        String nome = NOMES_ENTIDADES.get(aut);
        String base = (nome != null) ? (nome + " · " + aut) : aut;
        if (idFonte != null && !idFonte.isBlank() && !idFonte.trim().equalsIgnoreCase(aut)) {
            return base + " (" + idFonte.trim() + ")";
        }
        return base;
    }

    public static String formatarDataPt(String iso) {
        if (iso == null || iso.isBlank()) {
            return "—";
        }
        try {
            return FMT_PT_SEG.format(Instant.parse(iso.trim()));
        } catch (Exception e) {
            if (iso.length() >= 19 && iso.charAt(4) == '-' && iso.charAt(7) == '-') {
                String ano = iso.substring(0, 4);
                String mes = iso.substring(5, 7);
                String dia = iso.substring(8, 10);
                String hora = iso.substring(11, 19);
                return dia + "/" + mes + "/" + ano + " " + hora;
            }
            return iso;
        }
    }

    public static String encurtarId(String id) {
        if (id == null || id.isBlank()) {
            return "—";
        }
        String t = id.trim();
        return t.length() > 12 ? t.substring(0, 8) + "…" : t;
    }

    public static String formatarTempoRelativo(Instant evento, Instant agora) {
        if (evento == null || agora == null) {
            return "";
        }
        long segs = Math.max(0L, Duration.between(evento, agora).getSeconds());
        if (segs < 60) {
            return "agora mesmo";
        }
        long mins = segs / 60;
        if (mins < 60) {
            return "há " + mins + " min";
        }
        long horas = mins / 60;
        long remMins = mins % 60;
        if (horas < 24) {
            return remMins > 0 ? String.format("há %dh%02d", horas, remMins) : ("há " + horas + "h");
        }
        long dias = horas / 24;
        return dias == 1 ? "há 1 dia" : ("há " + dias + " dias");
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
}

package pt.uminho.map.painel.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;
import pt.uminho.map.painel.acessos.ControladorAcessos;
import pt.uminho.map.painel.acessos.SessaoUtilizador;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Gestor de Configuracoes ({O.5.0.1.c}) e Gestor de Parametros do Simulador ({O.5.1.1.c}).
 * Exposto como API REST administrativa em N7 (decisao M06), protegido por perfil ADMIN (REQ-SE01),
 * com auditoria obrigatoria em auditoria_config ({O.5.0.3.d}) e broadcast em map.config.updated (DC6/RNF08).
 */
@RestController
@RequestMapping("/api/admin")
public class ControladorAdmin {

    private static final Logger log = LoggerFactory.getLogger(ControladorAdmin.class);

    private static final Set<String> FORMATOS_SUPORTADOS = Set.of("CSV", "JSON", "GTFS", "SIMULADOR");
    private static final Set<String> CENARIOS_VALIDOS = Set.of("normal", "atraso", "dados-em-falta");

    private final ControladorAcessos controladorAcessos;
    private final RepositorioAdmin repositorioAdmin;
    private final ProducerTemplate producerTemplate;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;
    private final String simuladorUrl;

    @Autowired
    public ControladorAdmin(
            ControladorAcessos controladorAcessos,
            RepositorioAdmin repositorioAdmin,
            ProducerTemplate producerTemplate,
            ObjectMapper objectMapper,
            @Value("${map.simulador.url:http://localhost:8082}") String simuladorUrl) {
        this.controladorAcessos = controladorAcessos;
        this.repositorioAdmin = repositorioAdmin;
        this.producerTemplate = producerTemplate;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(2000);
        rf.setReadTimeout(3000);
        this.restTemplate = new RestTemplate(rf);
        this.simuladorUrl = simuladorUrl;
    }

    /** Construtor auxiliar para testes unitarios com RestTemplate mockado. */
    ControladorAdmin(
            ControladorAcessos controladorAcessos,
            RepositorioAdmin repositorioAdmin,
            ProducerTemplate producerTemplate,
            ObjectMapper objectMapper,
            RestTemplate restTemplate,
            String simuladorUrl) {
        this.controladorAcessos = controladorAcessos;
        this.repositorioAdmin = repositorioAdmin;
        this.producerTemplate = producerTemplate;
        this.objectMapper = objectMapper;
        this.restTemplate = restTemplate;
        this.simuladorUrl = simuladorUrl;
    }

    @GetMapping("/fontes")
    public ResponseEntity<?> listarFontes(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;
        return ResponseEntity.ok(repositorioAdmin.listarFontes());
    }

    @PostMapping("/fontes")
    public ResponseEntity<?> registarOuAtualizarFonte(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody Map<String, Object> body) {

        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;
        SessaoUtilizador admin = controladorAcessos.obterSessao(token).orElseThrow();

        String idFonte = texto(body, "idFonte");
        String autoridadeId = texto(body, "autoridadeId");
        if (autoridadeId == null) autoridadeId = idFonte;
        String nomeFonte = texto(body, "nomeFonte");
        if (nomeFonte == null) nomeFonte = "Fonte " + idFonte;
        String territorio = texto(body, "territorio");
        String tipoFluxo = texto(body, "tipoFluxo");
        if (tipoFluxo == null) tipoFluxo = "ESTATICO";
        String formatoOrigem = texto(body, "formatoOrigem");
        String conversorCodigo = texto(body, "conversorCodigo");
        if (conversorCodigo == null) conversorCodigo = formatoOrigem;
        String endpointOrigem = texto(body, "endpointOrigem");
        if (endpointOrigem == null) endpointOrigem = "TEMPO_REAL".equalsIgnoreCase(tipoFluxo) ? "INT-02" : "INT-01";
        boolean isSintetica = Boolean.TRUE.equals(body.get("isSintetica"));
        boolean ativa = !body.containsKey("ativa") || Boolean.TRUE.equals(body.get("ativa"));

        if (idFonte == null || formatoOrigem == null) {
            return ResponseEntity.badRequest().body(Map.of("erro", "Campos 'idFonte' e 'formatoOrigem' sao obrigatorios"));
        }

        String idFonteNorm = idFonte.toUpperCase(Locale.ROOT);
        String autoridadeNorm = autoridadeId.toUpperCase(Locale.ROOT);
        String formatoNorm = formatoOrigem.toUpperCase(Locale.ROOT);
        String conversorNorm = conversorCodigo.toUpperCase(Locale.ROOT);
        String fluxoNorm = tipoFluxo.toUpperCase(Locale.ROOT);

        // UC.5.0.1 A2: impedir ativacao se formato nao tem conversor suportado
        if (!FORMATOS_SUPORTADOS.contains(formatoNorm) || !FORMATOS_SUPORTADOS.contains(conversorNorm)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "erro", "Formato ou conversor nao suportado (suportados: CSV, JSON, GTFS, SIMULADOR)",
                    "formatoRecebido", formatoNorm
            ));
        }

        Optional<Map<String, Object>> anterior = repositorioAdmin.procurarFonte(idFonteNorm);
        repositorioAdmin.guardarFonte(
                idFonteNorm, autoridadeNorm, nomeFonte, territorio, fluxoNorm,
                isSintetica, formatoNorm, conversorNorm, endpointOrigem, ativa
        );

        Map<String, Object> novoEstado = new LinkedHashMap<>();
        novoEstado.put("idFonte", idFonteNorm);
        novoEstado.put("autoridadeId", autoridadeNorm);
        novoEstado.put("formatoOrigem", formatoNorm);
        novoEstado.put("conversorCodigo", conversorNorm);
        novoEstado.put("tipoFluxo", fluxoNorm);
        novoEstado.put("ativa", ativa);

        repositorioAdmin.registarAuditoria(
                "FONTE", idFonteNorm, anterior.isPresent() ? "ATUALIZAR" : "CRIAR",
                admin.nome(), anterior.orElse(null), novoEstado
        );
        publicarEventoConfig("FONTE_ATUALIZADA", idFonteNorm, admin.nome(), novoEstado);

        return ResponseEntity.status(anterior.isPresent() ? HttpStatus.OK : HttpStatus.CREATED).body(Map.of(
                "status", anterior.isPresent() ? "ATUALIZADA" : "CRIADA",
                "fonte", novoEstado
        ));
    }

    @GetMapping("/regras")
    public ResponseEntity<?> listarRegras(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;
        return ResponseEntity.ok(repositorioAdmin.listarRegras());
    }

    @PutMapping("/regras/{codigoRegra}")
    public ResponseEntity<?> atualizarRegra(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @PathVariable String codigoRegra,
            @RequestBody Map<String, Object> body) {

        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;
        SessaoUtilizador admin = controladorAcessos.obterSessao(token).orElseThrow();

        String codigoNorm = codigoRegra.trim().toUpperCase(Locale.ROOT);
        Optional<Map<String, Object>> anteriorOpt = repositorioAdmin.procurarRegra(codigoNorm);
        if (anteriorOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("erro", "Regra nao encontrada: " + codigoNorm));
        }

        Boolean ativa = body.containsKey("ativa") ? Boolean.valueOf(String.valueOf(body.get("ativa"))) : null;
        String mensagemNaoTecnica = texto(body, "mensagemNaoTecnica");
        String parametrosJson = null;
        if (body.containsKey("parametros") && body.get("parametros") != null) {
            try {
                parametrosJson = body.get("parametros") instanceof String s
                        ? s
                        : objectMapper.writeValueAsString(body.get("parametros"));
                objectMapper.readTree(parametrosJson);
            } catch (Exception e) {
                return ResponseEntity.badRequest().body(Map.of("erro", "parametros JSON invalido: " + e.getMessage()));
            }
        }

        repositorioAdmin.atualizarRegra(codigoNorm, ativa, parametrosJson, mensagemNaoTecnica);
        Map<String, Object> novoEstado = repositorioAdmin.procurarRegra(codigoNorm).orElse(body);

        repositorioAdmin.registarAuditoria(
                "REGRA", codigoNorm, "ATUALIZAR",
                admin.nome(), anteriorOpt.get(), novoEstado
        );
        publicarEventoConfig("REGRA_ATUALIZADA", codigoNorm, admin.nome(), novoEstado);

        return ResponseEntity.ok(Map.of("status", "ATUALIZADA", "regra", novoEstado));
    }

    @GetMapping("/simulador")
    public ResponseEntity<?> obterConfigSimulador(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;
        return ResponseEntity.ok(repositorioAdmin.obterConfigSimulador());
    }

    @PutMapping("/simulador")
    public ResponseEntity<?> atualizarConfigSimulador(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestBody Map<String, Object> body) {

        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;
        SessaoUtilizador admin = controladorAcessos.obterSessao(token).orElseThrow();

        int numVeiculos = inteiro(body, "numVeiculos", 20);
        int numRotas = inteiro(body, "numRotas", 5);
        int freq = inteiro(body, "frequenciaEventosSeg", 10);
        String cenario = texto(body, "cenarioAtivo");
        if (cenario == null) cenario = "normal";
        cenario = cenario.toLowerCase(Locale.ROOT);

        // UC.5.1.2: validar limites antes de guardar
        if (numVeiculos < 1 || numVeiculos > 500 || numRotas < 1 || numRotas > 5
                || freq < 1 || freq > 200 || !CENARIOS_VALIDOS.contains(cenario)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "erro", "Parametros fora dos limites validos (veiculos 1..500, rotas 1..5, freq 1..200, cenario normal|atraso|dados-em-falta)"
            ));
        }

        Map<String, Object> anterior = repositorioAdmin.obterConfigSimulador();
        repositorioAdmin.guardarConfigSimulador(numVeiculos, numRotas, freq, cenario);

        Map<String, Object> novoEstado = Map.of(
                "numVeiculos", numVeiculos,
                "numRotas", numRotas,
                "frequenciaEventosSeg", freq,
                "cenarioAtivo", cenario
        );
        repositorioAdmin.registarAuditoria("SIMULADOR", "DEFAULT", "ATUALIZAR", admin.nome(), anterior, novoEstado);
        publicarEventoConfig("SIMULADOR_ATUALIZADO", "DEFAULT", admin.nome(), novoEstado);

        return ResponseEntity.ok(Map.of("status", "GUARDADA", "configuracao", novoEstado));
    }

    @PostMapping("/simulador/start")
    public ResponseEntity<?> arrancarSimulador(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;

        Map<String, Object> cfg = repositorioAdmin.obterConfigSimulador();
        String url = String.format(
                "%s/api/simulador/start?numVeiculos=%s&numRotas=%s&eventosPorSegundo=%s&cenario=%s",
                simuladorUrl,
                cfg.getOrDefault("num_veiculos", 20),
                cfg.getOrDefault("num_rotas", 5),
                cfg.getOrDefault("frequencia_eventos_seg", 10),
                cfg.getOrDefault("cenario_ativo", "normal")
        );
        try {
            ResponseEntity<Map> resp = restTemplate.postForEntity(url, null, Map.class);
            repositorioAdmin.atualizarEstadoExecucaoSimulador(true);
            return ResponseEntity.status(resp.getStatusCode()).body(resp.getBody());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("erro", "Falha ao comunicar com simulador-eventos: " + e.getMessage()));
        }
    }

    @PostMapping("/simulador/stop")
    public ResponseEntity<?> pararSimulador(@RequestHeader(value = "X-Auth-Token", required = false) String token) {
        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;

        try {
            ResponseEntity<Map> resp = restTemplate.postForEntity(simuladorUrl + "/api/simulador/stop", null, Map.class);
            repositorioAdmin.atualizarEstadoExecucaoSimulador(false);
            return ResponseEntity.status(resp.getStatusCode()).body(resp.getBody());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("erro", "Falha ao parar simulador-eventos: " + e.getMessage()));
        }
    }

    @GetMapping("/auditoria")
    public ResponseEntity<?> listarAuditoria(
            @RequestHeader(value = "X-Auth-Token", required = false) String token,
            @RequestParam(name = "limite", defaultValue = "50") int limite) {
        ResponseEntity<?> erro = verificarAdmin(token);
        if (erro != null) return erro;
        return ResponseEntity.ok(repositorioAdmin.listarAuditoria(limite));
    }

    private ResponseEntity<?> verificarAdmin(String token) {
        Optional<SessaoUtilizador> sessao = controladorAcessos.obterSessao(token);
        if (sessao.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Autenticacao obrigatoria"));
        }
        if (!controladorAcessos.ehAdministrador(token)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("erro", "Operacao reservada ao perfil Administrador do MAP (REQ-SE01)"));
        }
        return null;
    }

    private void publicarEventoConfig(String tipoAlteracao, String entidadeId, String administrador, Map<String, Object> detalhes) {
        try {
            Map<String, Object> evento = new LinkedHashMap<>();
            evento.put("eventoId", UUID.randomUUID().toString());
            evento.put("tipoAlteracao", tipoAlteracao);
            evento.put("entidadeId", entidadeId);
            evento.put("administrador", administrador);
            evento.put("detalhes", detalhes);
            evento.put("timestampAlteracao", Instant.now().toString());

            String json = objectMapper.writeValueAsString(evento);
            producerTemplate.sendBodyAndHeader("direct:publicar-config-updated", json, KafkaConstants.KEY, entidadeId);
        } catch (Exception e) {
            log.warn("[N7-ADMIN] Configuracao gravada na BD, mas falha ao publicar em map.config.updated: {}", e.getMessage());
        }
    }

    private String texto(Map<String, Object> body, String chave) {
        Object v = body.get(chave);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private int inteiro(Map<String, Object> body, String chave, int padrao) {
        Object v = body.get(chave);
        if (v == null) return padrao;
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (Exception e) {
            return padrao;
        }
    }
}

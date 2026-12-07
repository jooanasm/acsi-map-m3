package pt.uminho.map.distribuicao.consumidores;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pt.uminho.map.distribuicao.exportacao.AgregadorConjuntos;
import pt.uminho.map.distribuicao.exportacao.ExportadorNapService;
import pt.uminho.map.distribuicao.exportacao.RepositorioExportacao;
import pt.uminho.map.distribuicao.model.RegistoCanonico;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Interface de Sistemas Consumidores ({O.3.1.1.i} / INT-04 - UC.3.1.1 e UC.3.1.2)
 * e endpoints operacionais do no N3.
 */
@RestController
@RequestMapping("/api")
public class ConsumidoresController {

    private final RepositorioConsumidores repositorioConsumidores;
    private final RepositorioExportacao repositorioExportacao;
    private final AgregadorConjuntos agregadorConjuntos;
    private final ExportadorNapService exportadorNapService;

    public ConsumidoresController(
            RepositorioConsumidores repositorioConsumidores,
            RepositorioExportacao repositorioExportacao,
            AgregadorConjuntos agregadorConjuntos,
            ExportadorNapService exportadorNapService) {
        this.repositorioConsumidores = repositorioConsumidores;
        this.repositorioExportacao = repositorioExportacao;
        this.agregadorConjuntos = agregadorConjuntos;
        this.exportadorNapService = exportadorNapService;
    }

    @GetMapping("/consumidores/dados")
    public ResponseEntity<?> obterDadosValidados(
            @RequestHeader(value = "X-Consumer-Key", required = false) String consumerKey,
            @RequestParam(name = "autoridadeId", required = false) String autoridadeId,
            @RequestParam(name = "tipoFluxo", required = false) String tipoFluxo,
            @RequestParam(name = "linhaId", required = false) String linhaId,
            @RequestParam(name = "limite", defaultValue = "50") int limite) {

        // UC.3.1.1 / REQ-SE02: autorizacao explicita do sistema consumidor externo
        Optional<String> consumidorOpt = repositorioConsumidores.autenticarConsumidor(consumerKey);
        if (consumidorOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of(
                    "status", "NAO_AUTORIZADO",
                    "mensagem", "Header X-Consumer-Key ausente, invalido ou consumidor inativo"
            ));
        }

        // UC.3.1.2: fornecer apenas registos validos mais recentes
        List<RegistoCanonico> dados = repositorioConsumidores.obterDadosValidosMaisRecentes(
                autoridadeId, tipoFluxo, linhaId, limite
        );

        Map<String, Object> resposta = new LinkedHashMap<>();
        resposta.put("consumidorId", consumidorOpt.get());
        resposta.put("atualizadoEm", Instant.now().toString());
        resposta.put("total", dados.size());
        resposta.put("registos", dados);
        return ResponseEntity.ok(resposta);
    }

    @GetMapping("/distribuicao/estado")
    public ResponseEntity<Map<String, Object>> estadoDistribuicao() {
        Map<String, Object> estado = new LinkedHashMap<>();
        estado.put("servico", "n3-distribuicao");
        estado.put("buffersAgregacao", agregadorConjuntos.estadoBuffers());
        try {
            estado.put("exportacoesPorEstado", repositorioExportacao.contarPorEstado());
        } catch (Exception e) {
            estado.put("exportacoesPorEstado", Map.of("erro", e.getMessage()));
        }
        return ResponseEntity.ok(estado);
    }

    @PostMapping("/distribuicao/flush")
    public ResponseEntity<Map<String, Object>> forcarFlushERetry() {
        agregadorConjuntos.flushEstatico();
        agregadorConjuntos.flushTempoReal();
        exportadorNapService.processarFilaRetry();
        return ResponseEntity.ok(Map.of(
                "status", "EXECUTADO",
                "buffersAgregacao", agregadorConjuntos.estadoBuffers()
        ));
    }
}

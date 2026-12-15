package pt.uminho.map.nap;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@RestController
@RequestMapping("/api/nap")
public class NapController {

    private final Map<String, Map<String, Object>> conjuntosRecebidos = new ConcurrentHashMap<>();
    private final AtomicBoolean ativo = new AtomicBoolean(true);
    private final AtomicInteger duplicadosDetetados = new AtomicInteger(0);

    @PostMapping("/conjuntos")
    public ResponseEntity<?> receberConjunto(@RequestBody Map<String, Object> payload) {
        if (!ativo.get()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of(
                            "estado", "ERRO",
                            "mensagem", "NAP temporariamente indisponivel (simulacao de falha)"
                    ));
        }

        // Aceita "conjuntoId" (contrato oficial das Fichas) ou "idConjunto" (compatibilidade)
        Object idObj = payload.containsKey("conjuntoId") ? payload.get("conjuntoId") : payload.get("idConjunto");
        String conjuntoId = idObj == null ? "" : String.valueOf(idObj).trim();

        if (conjuntoId.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "estado", "ERRO",
                            "mensagem", "Campo 'conjuntoId' e obrigatorio"
                    ));
        }

        boolean jaExistia = conjuntosRecebidos.containsKey(conjuntoId);
        if (jaExistia) {
            duplicadosDetetados.incrementAndGet();
        } else {
            Map<String, Object> registo = new HashMap<>(payload);
            registo.put("conjuntoId", conjuntoId);
            registo.put("recebidoEm", Instant.now().toString());
            conjuntosRecebidos.put(conjuntoId, registo);
        }

        return ResponseEntity.ok(Map.of(
                "estado", jaExistia ? "DUPLICADO_IGNORADO" : "ACEITE",
                "conjuntoId", conjuntoId,
                "totalRecebidos", conjuntosRecebidos.size(),
                "duplicadosDetetados", duplicadosDetetados.get()
        ));
    }

    @GetMapping("/conjuntos")
    public ResponseEntity<Collection> listarConjuntos() {
        return ResponseEntity.ok(conjuntosRecebidos.values());
    }

    @GetMapping("/estado")
    public ResponseEntity<?> obterEstado() {
        return ResponseEntity.ok(Map.of(
                "napAtivo", this.ativo.get(),
                "totalRecebidos", conjuntosRecebidos.size(),
                "duplicadosDetetados", duplicadosDetetados.get()
        ));
    }

    @PostMapping("/estado")
    public ResponseEntity<?> alterarEstado(@RequestParam boolean ativo) {
        this.ativo.set(ativo);
        return ResponseEntity.ok(Map.of(
                "napAtivo", this.ativo.get(),
                "mensagem", ativo ? "NAP ligado" : "NAP desligado (a devolver 503)"
        ));
    }
}
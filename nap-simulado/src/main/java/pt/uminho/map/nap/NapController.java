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

@RestController
@RequestMapping("/api/nap")
public class NapController {

    private final Map<String, Map<String, Object>> conjuntosRecebidos = new ConcurrentHashMap<>();
    private final AtomicBoolean ativo = new AtomicBoolean(true);

    @PostMapping("/conjuntos")
    public ResponseEntity<?> receberConjunto(@RequestBody Map<String, Object> payload) {
        if (!ativo.get()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of(
                            "estado", "ERRO",
                            "mensagem", "NAP temporariamente indisponivel (simulacao de falha)"
                    ));
        }

        String idConjunto = String.valueOf(payload.getOrDefault("idConjunto", "")).trim();
        if (idConjunto.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "estado", "ERRO",
                            "mensagem", "Campo 'idConjunto' e obrigatorio"
                    ));
        }

        boolean jaExistia = conjuntosRecebidos.containsKey(idConjunto);
        if (!jaExistia) {
            Map<String, Object> registo = new HashMap<>(payload);
            registo.put("recebidoEm", Instant.now().toString());
            conjuntosRecebidos.put(idConjunto, registo);
        }

        return ResponseEntity.ok(Map.of(
                "estado", jaExistia ? "DUPLICADO_IGNORADO" : "ACEITE",
                "idConjunto", idConjunto,
                "totalRecebidos", conjuntosRecebidos.size()
        ));
    }

    @GetMapping("/conjuntos")
    public ResponseEntity<Collection<Map<String, Object>>> listarConjuntos() {
        return ResponseEntity.ok(conjuntosRecebidos.values());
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
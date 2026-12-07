package pt.uminho.map.validacao.routes;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.uminho.map.validacao.config.CacheConfiguracao;

import java.util.Map;

@RestController
@RequestMapping("/api/validacao")
public class HealthController {

    private final CacheConfiguracao cacheConfiguracao;

    public HealthController(CacheConfiguracao cacheConfiguracao) {
        this.cacheConfiguracao = cacheConfiguracao;
    }

    @GetMapping("/estado")
    public ResponseEntity<Map<String, Object>> estado() {
        return ResponseEntity.ok(Map.of(
                "servico", "n2-validacao",
                "regrasCarregadas", cacheConfiguracao.listarRegras().size(),
                "regras", cacheConfiguracao.listarRegras()
        ));
    }

    @PostMapping("/recarregar-config")
    public ResponseEntity<Map<String, Object>> recarregarConfig() {
        cacheConfiguracao.recarregar();
        return ResponseEntity.ok(Map.of(
                "status", "RECARREGADO",
                "regrasCarregadas", cacheConfiguracao.listarRegras().size()
        ));
    }
}

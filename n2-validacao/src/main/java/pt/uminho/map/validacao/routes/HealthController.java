package pt.uminho.map.validacao.routes;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.uminho.map.validacao.config.CacheConfiguracao;
import pt.uminho.map.validacao.config.MetricasPipelineN2;
import pt.uminho.map.validacao.conversores.RegistryConversores;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/validacao")
public class HealthController {

    private final CacheConfiguracao cacheConfiguracao;
    private final RegistryConversores registryConversores;
    private final MetricasPipelineN2 metricasPipeline;

    public HealthController(
            CacheConfiguracao cacheConfiguracao,
            RegistryConversores registryConversores,
            MetricasPipelineN2 metricasPipeline) {
        this.cacheConfiguracao = cacheConfiguracao;
        this.registryConversores = registryConversores;
        this.metricasPipeline = metricasPipeline;
    }

    @GetMapping("/estado")
    public ResponseEntity<Map<String, Object>> estado() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("servico", "n2-validacao");
        body.put("conversoresRegistados", registryConversores.listarFormatosSuportados());
        body.put("fontesConfiguradas", cacheConfiguracao.listarConversoresPorFonte());
        body.put("regrasCarregadas", cacheConfiguracao.listarRegras().size());
        body.put("metricasPipeline", metricasPipeline.snapshot());
        body.put("regras", cacheConfiguracao.listarRegras());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/metricas")
    public ResponseEntity<Map<String, Object>> metricas() {
        return ResponseEntity.ok(metricasPipeline.snapshot());
    }

    @PostMapping("/recarregar-config")
    public ResponseEntity<Map<String, Object>> recarregarConfig() {
        cacheConfiguracao.recarregar();
        return ResponseEntity.ok(Map.of(
                "status", "RECARREGADO",
                "regrasCarregadas", cacheConfiguracao.listarRegras().size(),
                "fontesConfiguradas", cacheConfiguracao.listarConversoresPorFonte().size()
        ));
    }
}

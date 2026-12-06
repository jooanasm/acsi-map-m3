package pt.uminho.map.simulador;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

@RestController
@RequestMapping("/api/simulador")
public class SimuladorController {

    private static final String[] CORREDORES = {
        "BRAGA-CENTRO", "GUIMARAES-AZUREM", "BARCELOS-N103", "FAMALICAO-A3", "VIANA-LIMA"
    };

    private final ProducerTemplate producerTemplate;
    private final ObjectMapper objectMapper;
    private final Random random = new Random();

    private volatile boolean ativo = true;
    private long totalEmitidos = 0;

    public SimuladorController(ProducerTemplate producerTemplate, ObjectMapper objectMapper) {
        this.producerTemplate = producerTemplate;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/estado")
    public ResponseEntity estado() {
        return ResponseEntity.ok(Map.of(
            "servico", "simulador-eventos",
            "ativo", ativo,
            "totalEmitidos", totalEmitidos
        ));
    }

    @PostMapping("/estado")
    public ResponseEntity alterarEstado(@RequestParam(name = "ativo") boolean novoEstado) {
        this.ativo = novoEstado;
        return ResponseEntity.ok(Map.of(
            "ativo", this.ativo,
            "totalEmitidos", this.totalEmitidos
        ));
    }

    @PostMapping("/emitir")
    public ResponseEntity emitirEvento(
            @RequestParam(name = "cenario", defaultValue = "normal") String cenario,
            @RequestParam(name = "fonte", defaultValue = "SIMULADOR") String fonte) {

        if (!ativo) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "status", "PAUSADO",
                "mensagem", "Simulador em pausa; ative com POST /api/simulador/estado?ativo=true"
            ));
        }

        Map<String, Object> evento = construirEvento(cenario.toLowerCase(), fonte.toUpperCase());
        publicar(evento);
        totalEmitidos++;

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
            "status", "EMITIDO",
            "cenario", cenario.toLowerCase(),
            "totalEmitidos", totalEmitidos,
            "evento", evento
        ));
    }

    @PostMapping("/lote")
    public ResponseEntity emitirLote(
            @RequestParam(name = "quantidade", defaultValue = "5") int quantidade,
            @RequestParam(name = "cenario", defaultValue = "normal") String cenario,
            @RequestParam(name = "fonte", defaultValue = "SIMULADOR") String fonte) {

        if (!ativo) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "status", "PAUSADO",
                "mensagem", "Simulador em pausa; ative com POST /api/simulador/estado?ativo=true"
            ));
        }

        int limite = Math.max(1, Math.min(quantidade, 200));
        List ids = new ArrayList();

        for (int i = 0; i < limite; i++) {
            Map<String, Object> evento = construirEvento(cenario.toLowerCase(), fonte.toUpperCase());
            publicar(evento);
            totalEmitidos++;
            ids.add(evento.get("idRegisto"));
        }

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
            "status", "LOTE_EMITIDO",
            "cenario", cenario.toLowerCase(),
            "quantidadeEmitida", limite,
            "totalEmitidos", totalEmitidos,
            "idsRegisto", ids
        ));
    }

    private Map<String, Object> construirEvento(String cenario, String fonte) {
        String idRegisto = UUID.randomUUID().toString();
        String idLote = UUID.randomUUID().toString();
        String corredor = CORREDORES[random.nextInt(CORREDORES.length)];
        double lat = 41.35 + (random.nextDouble() * 0.45);
        double lon = -8.85 + (random.nextDouble() * 0.55);
        int velocidade = 25 + random.nextInt(85);

        Instant timestampEvento = Instant.now();
        if ("atraso".equals(cenario)) {
            timestampEvento = timestampEvento.minusSeconds(180);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("idVeiculo", "VEIC-" + (100 + random.nextInt(900)));
        payload.put("corredor", corredor);
        payload.put("latitude", Math.round(lat * 100000.0) / 100000.0);
        payload.put("longitude", Math.round(lon * 100000.0) / 100000.0);
        payload.put("velocidadeKmh", velocidade);
        payload.put("timestampEvento", timestampEvento.toString());

        if ("dados-em-falta".equals(cenario)) {
            payload.remove("latitude");
            payload.put("velocidadeKmh", null);
        }

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("idRegisto", idRegisto);
        envelope.put("idLote", idLote);
        envelope.put("idFonte", fonte);
        envelope.put("formato", "JSON");
        envelope.put("cenarioSimulacao", cenario);
        envelope.put("timestampRececao", Instant.now().toString());
        envelope.put("payloadBruto", payload);
        return envelope;
    }

    private void publicar(Map<String, Object> mensagem) {
        try {
            String json = objectMapper.writeValueAsString(mensagem);
            producerTemplate.asyncSendBody("direct:publicar-simulado", json);
        } catch (Exception ignored) {
        }
    }
}
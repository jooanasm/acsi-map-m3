package pt.uminho.map.simulador;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/simulador")
public class SimuladorController {

    private final MotorSimulacao motor;

    public SimuladorController(MotorSimulacao motor) {
        this.motor = motor;
    }

    @GetMapping("/estado")
    public ResponseEntity<Map<String, Object>> estado() {
        return ResponseEntity.ok(motor.obterEstado());
    }

    @PostMapping("/estado")
    public ResponseEntity<Map<String, Object>> alterarEstado(@RequestParam(name = "ativo") boolean novoEstado) {
        motor.setAtivo(novoEstado);
        return ResponseEntity.ok(motor.obterEstado());
    }

    @PostMapping("/start")
    public ResponseEntity<Map<String, Object>> arrancar(
            @RequestParam(name = "numVeiculos", required = false) Integer numVeiculos,
            @RequestParam(name = "numRotas", required = false) Integer numRotas,
            @RequestParam(name = "eventosPorSegundo", required = false) Integer eventosPorSegundo,
            @RequestParam(name = "cenario", required = false) String cenario,
            @RequestParam(name = "fonte", required = false) String fonte) {

        boolean iniciado = motor.iniciar(numVeiculos, numRotas, eventosPorSegundo, cenario, fonte);
        if (!iniciado) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "status", "JA_EM_EXECUCAO",
                    "mensagem", "Ja existe uma simulacao ativa; pare com POST /api/simulador/stop antes de reiniciar",
                    "estado", motor.obterEstado()
            ));
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "INICIADO",
                "estado", motor.obterEstado()
        ));
    }

    @PostMapping("/stop")
    public ResponseEntity<Map<String, Object>> parar() {
        return ResponseEntity.ok(Map.of(
                "status", "PARADO",
                "estado", motor.parar()
        ));
    }

    @PostMapping("/emitir")
    public ResponseEntity<?> emitirEvento(
            @RequestParam(name = "cenario", defaultValue = "normal") String cenario,
            @RequestParam(name = "fonte", defaultValue = "SIMULADOR") String fonte) {

        if (!motor.isAtivo()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                    "status", "PAUSADO",
                    "mensagem", "Simulador em pausa; ative com POST /api/simulador/estado?ativo=true"
            ));
        }

        try {
            Map<String, Object> evento = motor.emitirUnitario(cenario, fonte);
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                    "status", "EMITIDO",
                    "cenario", cenario.toLowerCase(),
                    "totalEmitidos", motor.obterEstado().get("totalEmitidos"),
                    "evento", evento
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                    "status", "ERRO_KAFKA",
                    "mensagem", "Nao foi possivel publicar evento no Kafka: " + e.getMessage()
            ));
        }
    }

    @PostMapping("/lote")
    public ResponseEntity<?> emitirLote(
            @RequestParam(name = "quantidade", defaultValue = "5") int quantidade,
            @RequestParam(name = "cenario", defaultValue = "normal") String cenario,
            @RequestParam(name = "fonte", defaultValue = "SIMULADOR") String fonte) {

        if (!motor.isAtivo()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                    "status", "PAUSADO",
                    "mensagem", "Simulador em pausa; ative com POST /api/simulador/estado?ativo=true"
            ));
        }

        int limite = Math.max(1, Math.min(quantidade, 200));
        List<Object> ids = new ArrayList<>();
        try {
            for (int i = 0; i < limite; i++) {
                Map<String, Object> evento = motor.emitirUnitario(cenario, fonte);
                ids.add(evento.get("idRegisto"));
            }
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                    "status", "LOTE_EMITIDO",
                    "cenario", cenario.toLowerCase(),
                    "quantidadeEmitida", limite,
                    "totalEmitidos", motor.obterEstado().get("totalEmitidos"),
                    "idsRegisto", ids
            ));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                    "status", "ERRO_KAFKA",
                    "mensagem", "Falha ao emitir lote para o Kafka: " + e.getMessage()
            ));
        }
    }
}

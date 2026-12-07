package pt.uminho.map.simulador;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Motor de Simulacao ({O.1.1.2.c}) e Interface do Simulador ({O.1.1.3.i} / INT-02).
 * Suporta execucao continua parametrizavel (CS5: 20 veiculos em 5 rotas; RNF06: 10 a 50+ ev/s)
 * e emite RegistoBruto conforme Contrato v1.0 (formato="SIMULADOR", payloadBruto como JSON string).
 */
@Service
public class MotorSimulacao {

    private static final Logger log = LoggerFactory.getLogger(MotorSimulacao.class);

    static final String[] CORREDORES = {
            "BRAGA-CENTRO",
            "GUIMARAES-AZUREM",
            "BARCELOS-N103",
            "FAMALICAO-A3",
            "VIANA-LIMA"
    };

    private static final double[][] COORDS_BASE = {
            {41.5454, -8.4265}, // Braga
            {41.4425, -8.2918}, // Guimaraes
            {41.5388, -8.6151}, // Barcelos
            {41.4080, -8.5198}, // Famalicao
            {41.6932, -8.8329}  // Viana do Castelo
    };

    private final ProducerTemplate producerTemplate;
    private final ObjectMapper objectMapper;
    private final Random random = new Random();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "map-simulador-loop");
        t.setDaemon(true);
        return t;
    });

    private final AtomicBoolean ativo = new AtomicBoolean(true);
    private final AtomicBoolean emExecucao = new AtomicBoolean(false);
    private final AtomicLong totalEmitidos = new AtomicLong(0);
    private final AtomicLong eventosNaExecucao = new AtomicLong(0);
    private final AtomicInteger indiceVeiculo = new AtomicInteger(0);

    private volatile int numVeiculos;
    private volatile int numRotas;
    private volatile int eventosPorSegundo;
    private volatile String cenario;
    private volatile String fonte;
    private volatile String idExecucao;
    private volatile Instant inicioExecucao;
    private volatile Instant fimExecucao;
    private volatile ScheduledFuture<?> tarefaAgendada;
    private double acumuladorTicks = 0.0;

    public MotorSimulacao(
            ProducerTemplate producerTemplate,
            ObjectMapper objectMapper,
            @Value("${map.simulador.num-veiculos:20}") int numVeiculos,
            @Value("${map.simulador.num-rotas:5}") int numRotas,
            @Value("${map.simulador.eventos-por-segundo:10}") int eventosPorSegundo,
            @Value("${map.simulador.cenario:normal}") String cenario,
            @Value("${map.simulador.fonte:SIMULADOR}") String fonte) {
        this.producerTemplate = producerTemplate;
        this.objectMapper = objectMapper;
        this.numVeiculos = numVeiculos;
        this.numRotas = numRotas;
        this.eventosPorSegundo = eventosPorSegundo;
        this.cenario = cenario;
        this.fonte = fonte;
    }

    public synchronized boolean iniciar(
            Integer reqVeiculos,
            Integer reqRotas,
            Integer reqEventosPorSegundo,
            String reqCenario,
            String reqFonte) {

        if (emExecucao.get()) {
            return false;
        }
        if (reqVeiculos != null) {
            this.numVeiculos = Math.max(1, Math.min(reqVeiculos, 500));
        }
        if (reqRotas != null) {
            this.numRotas = Math.max(1, Math.min(reqRotas, CORREDORES.length));
        }
        if (reqEventosPorSegundo != null) {
            this.eventosPorSegundo = Math.max(1, Math.min(reqEventosPorSegundo, 200));
        }
        if (reqCenario != null && !reqCenario.isBlank()) {
            this.cenario = reqCenario.trim().toLowerCase(Locale.ROOT);
        }
        if (reqFonte != null && !reqFonte.isBlank()) {
            this.fonte = reqFonte.trim().toUpperCase(Locale.ROOT);
        }

        this.ativo.set(true);
        this.idExecucao = "SIM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        this.inicioExecucao = Instant.now();
        this.fimExecucao = null;
        this.eventosNaExecucao.set(0);
        this.acumuladorTicks = 0.0;
        this.emExecucao.set(true);

        // Tick a cada 100 ms: permite atingir com precisao 10 ev/s, 50 ev/s (pico 5x), etc.
        this.tarefaAgendada = scheduler.scheduleAtFixedRate(this::executarTick, 0, 100, TimeUnit.MILLISECONDS);
        log.info("[SIMULADOR] Execucao {} iniciada: {} veiculos, {} rotas, {} ev/s, cenario={}",
                idExecucao, numVeiculos, numRotas, eventosPorSegundo, cenario);
        return true;
    }

    public synchronized Map<String, Object> parar() {
        if (tarefaAgendada != null) {
            tarefaAgendada.cancel(false);
            tarefaAgendada = null;
        }
        boolean estavaAtivo = emExecucao.getAndSet(false);
        if (estavaAtivo) {
            this.fimExecucao = Instant.now();
            log.info("[SIMULADOR] Execucao {} parada. Eventos emitidos nesta execucao: {}",
                    idExecucao, eventosNaExecucao.get());
        }
        return obterEstado();
    }

    private void executarTick() {
        if (!emExecucao.get() || !ativo.get()) {
            return;
        }
        try {
            acumuladorTicks += (eventosPorSegundo / 10.0);
            int emitirAgora = (int) Math.floor(acumuladorTicks);
            acumuladorTicks -= emitirAgora;

            for (int i = 0; i < emitirAgora; i++) {
                Map<String, Object> envelope = construirEnvelope(this.cenario, this.fonte, this.idExecucao);
                publicarEnvelope(envelope);
                eventosNaExecucao.incrementAndGet();
                totalEmitidos.incrementAndGet();
            }
        } catch (Exception e) {
            log.error("[SIMULADOR] Falha no ciclo de geracao {}: {}", idExecucao, e.getMessage());
        }
    }

    public Map<String, Object> emitirUnitario(String cenarioParam, String fonteParam) throws Exception {
        String cen = (cenarioParam != null && !cenarioParam.isBlank())
                ? cenarioParam.trim().toLowerCase(Locale.ROOT)
                : this.cenario;
        String fnt = (fonteParam != null && !fonteParam.isBlank())
                ? fonteParam.trim().toUpperCase(Locale.ROOT)
                : this.fonte;
        String lote = this.idExecucao != null ? this.idExecucao : "SIM-MANUAL-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> envelope = construirEnvelope(cen, fnt, lote);
        publicarEnvelope(envelope);
        totalEmitidos.incrementAndGet();
        return envelope;
    }

    Map<String, Object> construirEnvelope(String cen, String fnt, String idLote) throws Exception {
        int veiculoNum = (indiceVeiculo.getAndIncrement() % Math.max(1, numVeiculos)) + 1;
        int rotaIdx = (veiculoNum - 1) % Math.max(1, Math.min(numRotas, CORREDORES.length));
        String linhaId = CORREDORES[rotaIdx];
        String idVeiculo = String.format("VEIC-%02d", veiculoNum);

        double baseLat = COORDS_BASE[rotaIdx][0];
        double baseLon = COORDS_BASE[rotaIdx][1];
        double lat = Math.round((baseLat + (random.nextDouble() - 0.5) * 0.04) * 100000.0) / 100000.0;
        double lon = Math.round((baseLon + (random.nextDouble() - 0.5) * 0.04) * 100000.0) / 100000.0;
        double velocidade = Math.round((15.0 + random.nextDouble() * 55.0) * 10.0) / 10.0;
        int atrasoSegundos = "atraso".equals(cen) ? (180 + random.nextInt(240)) : 0;
        Instant agora = Instant.now();

        Map<String, Object> payloadObj = new LinkedHashMap<>();
        payloadObj.put("idVeiculo", idVeiculo);
        payloadObj.put("linhaId", linhaId);
        payloadObj.put("latitude", lat);
        payloadObj.put("longitude", lon);
        payloadObj.put("velocidadeKmh", velocidade);
        payloadObj.put("atrasoSegundos", atrasoSegundos);
        payloadObj.put("timestampEvento", agora.toString());

        if ("dados-em-falta".equals(cen)) {
            payloadObj.remove("latitude");
            payloadObj.put("velocidadeKmh", null);
        }

        // Contrato v1.0: payloadBruto e SEMPRE uma string JSON serializada
        String payloadBrutoStr = objectMapper.writeValueAsString(payloadObj);
        String idRegisto = gerarIdDeterministico(fnt, payloadBrutoStr, agora.toString(), idVeiculo);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("idRegisto", idRegisto);
        envelope.put("idLote", idLote);
        envelope.put("idFonte", fnt);
        envelope.put("autoridadeId", fnt);
        envelope.put("formato", "SIMULADOR");
        envelope.put("tipoFluxo", "TEMPO_REAL");
        envelope.put("cenarioSimulacao", cen);
        envelope.put("timestampRececao", agora.toString());
        envelope.put("payloadBruto", payloadBrutoStr);
        return envelope;
    }

    private void publicarEnvelope(Map<String, Object> envelope) throws Exception {
        String json = objectMapper.writeValueAsString(envelope);
        // Chave de particionamento = idVeiculo: preserva ordem estrita por veiculo e distribui pelas 3 particoes (RNF06)
        String chaveParticao = extrairIdVeiculo(envelope);
        producerTemplate.sendBodyAndHeader("direct:publicar-simulado", json, KafkaConstants.KEY, chaveParticao);
    }

    private String extrairIdVeiculo(Map<String, Object> envelope) {
        try {
            Object payload = envelope.get("payloadBruto");
            if (payload instanceof String payloadStr) {
                var node = objectMapper.readTree(payloadStr);
                if (node.hasNonNull("idVeiculo") && !node.get("idVeiculo").asText().isBlank()) {
                    return node.get("idVeiculo").asText();
                }
            }
        } catch (Exception ignored) {
        }
        return String.valueOf(envelope.getOrDefault("autoridadeId", "SIMULADOR"));
    }

    static String gerarIdDeterministico(String fonte, String payloadBruto, String timestamp, String idVeiculo) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String base = fonte + "|SIMULADOR|" + idVeiculo + "|" + timestamp + "|" + payloadBruto;
            return HexFormat.of().formatHex(md.digest(base.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponivel", e);
        }
    }

    public boolean isAtivo() {
        return ativo.get();
    }

    public void setAtivo(boolean novoEstado) {
        this.ativo.set(novoEstado);
        if (!novoEstado && emExecucao.get()) {
            parar();
        }
    }

    public boolean isEmExecucao() {
        return emExecucao.get();
    }

    public Map<String, Object> obterEstado() {
        Map<String, Object> estado = new LinkedHashMap<>();
        estado.put("servico", "simulador-eventos");
        estado.put("ativo", ativo.get());
        estado.put("emExecucao", emExecucao.get());
        estado.put("idExecucao", idExecucao);
        estado.put("numVeiculos", numVeiculos);
        estado.put("numRotas", numRotas);
        estado.put("eventosPorSegundo", eventosPorSegundo);
        estado.put("cenario", cenario);
        estado.put("fonte", fonte);
        estado.put("eventosNaExecucao", eventosNaExecucao.get());
        estado.put("totalEmitidos", totalEmitidos.get());
        estado.put("inicioExecucao", inicioExecucao != null ? inicioExecucao.toString() : null);
        estado.put("fimExecucao", fimExecucao != null ? fimExecucao.toString() : null);
        return estado;
    }

    @PreDestroy
    public void encerrar() {
        parar();
        scheduler.shutdownNow();
    }
}

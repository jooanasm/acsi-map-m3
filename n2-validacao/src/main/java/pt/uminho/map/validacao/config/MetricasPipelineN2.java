package pt.uminho.map.validacao.config;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.DoubleAdder;

/**
 * Contadores e metricas de observabilidade em tempo real por filtro do pipeline N2
 * (Pipes & Filters: {O.2.0.1.c} -> {O.2.0.2.c} -> {O.2.0.3.c} e Dead-Letter {O.2.1.1.c}).
 */
@Component
public class MetricasPipelineN2 {

    private final AtomicLong recebidosCh1 = new AtomicLong();
    private final AtomicLong normalizadosOk = new AtomicLong();
    private final AtomicLong falhasNormalizacao = new AtomicLong();
    private final AtomicLong validadosSintaticaOk = new AtomicLong();
    private final AtomicLong falhasSintatica = new AtomicLong();
    private final AtomicLong validadosSemanticaOk = new AtomicLong();
    private final AtomicLong falhasSemantica = new AtomicLong();
    private final AtomicLong publicadosCh2 = new AtomicLong();
    private final AtomicLong encaminhadosCh3 = new AtomicLong();

    private final DoubleAdder somaDuracaoNormalizacaoMs = new DoubleAdder();
    private final DoubleAdder somaDuracaoPipelineMs = new DoubleAdder();
    private final Map<String, AtomicLong> normalizadosPorConversor = new ConcurrentHashMap<>();

    public void registarRecebidoCh1() {
        recebidosCh1.incrementAndGet();
    }

    public void registarNormalizacaoOk(String conversorUsado, double duracaoMs) {
        normalizadosOk.incrementAndGet();
        somaDuracaoNormalizacaoMs.add(duracaoMs);
        if (conversorUsado != null && !conversorUsado.isBlank()) {
            normalizadosPorConversor
                    .computeIfAbsent(conversorUsado, k -> new AtomicLong())
                    .incrementAndGet();
        }
    }

    public void registarValidacaoSintaticaOk() {
        validadosSintaticaOk.incrementAndGet();
    }

    public void registarValidacaoSemanticaOk() {
        validadosSemanticaOk.incrementAndGet();
    }

    public void registarPublicadoCh2(double duracaoPipelineMs) {
        publicadosCh2.incrementAndGet();
        somaDuracaoPipelineMs.add(duracaoPipelineMs);
    }

    public void registarFalhaFase(String faseFalha) {
        encaminhadosCh3.incrementAndGet();
        if ("NORMALIZACAO".equalsIgnoreCase(faseFalha)) {
            falhasNormalizacao.incrementAndGet();
        } else if ("VALIDACAO_SINTATICA".equalsIgnoreCase(faseFalha)) {
            falhasSintatica.incrementAndGet();
        } else if ("VALIDACAO_SEMANTICA".equalsIgnoreCase(faseFalha)) {
            falhasSemantica.incrementAndGet();
        }
    }

    public Map<String, Object> snapshot() {
        long normOk = normalizadosOk.get();
        long pubOk = publicadosCh2.get();
        double mediaNorm = normOk > 0 ? Math.round((somaDuracaoNormalizacaoMs.sum() / normOk) * 1000.0) / 1000.0 : 0.0;
        double mediaPipe = pubOk > 0 ? Math.round((somaDuracaoPipelineMs.sum() / pubOk) * 1000.0) / 1000.0 : 0.0;

        Map<String, Long> porConversor = new TreeMap<>();
        normalizadosPorConversor.forEach((k, v) -> porConversor.put(k, v.get()));

        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("pipe1RecebidosCh1", recebidosCh1.get());
        snap.put("filter1NormalizadosOk", normOk);
        snap.put("filter1FalhasNormalizacao", falhasNormalizacao.get());
        snap.put("filter1LatenciaMediaMs", mediaNorm);
        snap.put("filter1PorConversor", porConversor);
        snap.put("filter2SintaticaOk", validadosSintaticaOk.get());
        snap.put("filter2FalhasSintatica", falhasSintatica.get());
        snap.put("filter3SemanticaOk", validadosSemanticaOk.get());
        snap.put("filter3FalhasSemantica", falhasSemantica.get());
        snap.put("pipe4PublicadosCh2", pubOk);
        snap.put("deadLetterEncaminhadosCh3", encaminhadosCh3.get());
        snap.put("pipelineLatenciaMediaMs", mediaPipe);
        return snap;
    }
}

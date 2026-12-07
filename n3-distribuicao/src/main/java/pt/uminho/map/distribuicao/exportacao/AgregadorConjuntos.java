package pt.uminho.map.distribuicao.exportacao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.uminho.map.distribuicao.conversores.ConversorNapAdapter;
import pt.uminho.map.distribuicao.model.ConjuntoExportacao;
import pt.uminho.map.distribuicao.model.RegistoCanonico;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Padrao EIP Aggregator (UC.3.0.1 / M03):
 *  - Verifica duplamente estadoValidacao == "VALIDO" (tolerancia zero RES-O03);
 *  - Agrupa por tipoFluxo (ESTATICO -> NeTEx; TEMPO_REAL -> SIRI);
 *  - Fecha por tamanho (500 estatico / 100 tempo real) ou janela temporal configuravel;
 *  - Gera conjuntoId deterministico (SHA-256 dos idsRegistos ordenados).
 */
@Service
public class AgregadorConjuntos {

    private static final Logger log = LoggerFactory.getLogger(AgregadorConjuntos.class);

    private final Map<String, ConversorNapAdapter> adaptadoresPorFluxo = new LinkedHashMap<>();
    private final ExportadorNapService exportadorNap;

    private final List<RegistoCanonico> bufferEstatico = new ArrayList<>();
    private final List<RegistoCanonico> bufferTempoReal = new ArrayList<>();

    private final int tamanhoMaxEstatico;
    private final int tamanhoMaxTempoReal;

    public AgregadorConjuntos(
            List<ConversorNapAdapter> adaptadores,
            ExportadorNapService exportadorNap,
            @Value("${map.nap.aggregation-static-size:500}") int tamanhoMaxEstatico,
            @Value("${map.nap.aggregation-rt-size:100}") int tamanhoMaxTempoReal) {
        this.exportadorNap = exportadorNap;
        this.tamanhoMaxEstatico = tamanhoMaxEstatico;
        this.tamanhoMaxTempoReal = tamanhoMaxTempoReal;
        for (ConversorNapAdapter a : adaptadores) {
            adaptadoresPorFluxo.put(a.getTipoFluxoSuportado().toUpperCase(Locale.ROOT), a);
        }
    }

    public boolean adicionar(RegistoCanonico registo) {
        if (registo == null || !"VALIDO".equalsIgnoreCase(registo.estadoValidacao())) {
            // UC.3.0.1 A2 / RES-O03: dado nao valido nunca e agregado nem exportado
            log.warn("[N3-AGREGADOR] Registo ignorado por nao ter estado VALIDO: {}",
                    registo != null ? registo.idRegisto() : "null");
            return false;
        }

        String fluxo = registo.tipoFluxo() != null
                ? registo.tipoFluxo().trim().toUpperCase(Locale.ROOT)
                : "ESTATICO";

        List<RegistoCanonico> lotePronto = null;
        if ("TEMPO_REAL".equals(fluxo)) {
            synchronized (bufferTempoReal) {
                bufferTempoReal.add(registo);
                if (bufferTempoReal.size() >= tamanhoMaxTempoReal) {
                    lotePronto = new ArrayList<>(bufferTempoReal);
                    bufferTempoReal.clear();
                }
            }
        } else {
            synchronized (bufferEstatico) {
                bufferEstatico.add(registo);
                if (bufferEstatico.size() >= tamanhoMaxEstatico) {
                    lotePronto = new ArrayList<>(bufferEstatico);
                    bufferEstatico.clear();
                }
            }
        }

        if (lotePronto != null) {
            construirConjunto(fluxo, lotePronto).ifPresent(exportadorNap::exportar);
        }
        return true;
    }

    @Scheduled(fixedDelayString = "${map.nap.aggregation-static-ms:5000}")
    public void flushEstatico() {
        List<RegistoCanonico> lote;
        synchronized (bufferEstatico) {
            if (bufferEstatico.isEmpty()) {
                return;
            }
            lote = new ArrayList<>(bufferEstatico);
            bufferEstatico.clear();
        }
        construirConjunto("ESTATICO", lote).ifPresent(exportadorNap::exportar);
    }

    @Scheduled(fixedDelayString = "${map.nap.aggregation-rt-ms:2000}")
    public void flushTempoReal() {
        List<RegistoCanonico> lote;
        synchronized (bufferTempoReal) {
            if (bufferTempoReal.isEmpty()) {
                return;
            }
            lote = new ArrayList<>(bufferTempoReal);
            bufferTempoReal.clear();
        }
        construirConjunto("TEMPO_REAL", lote).ifPresent(exportadorNap::exportar);
    }

    public Optional<ConjuntoExportacao> construirConjunto(String tipoFluxo, List<RegistoCanonico> registos) {
        List<RegistoCanonico> validos = registos.stream()
                .filter(r -> r != null && "VALIDO".equalsIgnoreCase(r.estadoValidacao()))
                .toList();
        if (validos.isEmpty()) {
            return Optional.empty();
        }

        String fluxo = tipoFluxo.toUpperCase(Locale.ROOT);
        ConversorNapAdapter adapter = adaptadoresPorFluxo.get(fluxo);
        if (adapter == null) {
            throw new IllegalStateException("Nenhum adaptador NAP configurado para tipoFluxo: " + fluxo);
        }

        List<String> ids = validos.stream()
                .map(RegistoCanonico::idRegisto)
                .distinct()
                .sorted()
                .toList();

        String conjuntoId = gerarConjuntoIdDeterministico(adapter.getFormatoSaida(), ids);
        String payload = adapter.converter(conjuntoId, validos);

        Set<String> autoridades = validos.stream()
                .map(RegistoCanonico::autoridadeId)
                .filter(a -> a != null && !a.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        String autoridade = autoridades.size() == 1 ? autoridades.iterator().next() : "MULTIPLA";

        return Optional.of(new ConjuntoExportacao(
                conjuntoId,
                autoridade,
                adapter.getFormatoSaida(),
                fluxo,
                adapter.getVersaoSchema(),
                validos.size(),
                ids,
                payload,
                0,
                "PENDENTE",
                null,
                Instant.now().toString(),
                null
        ));
    }

    static String gerarConjuntoIdDeterministico(String formato, List<String> idsOrdenados) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String base = formato + "|" + String.join(",", idsOrdenados);
            String hex = HexFormat.of().formatHex(md.digest(base.getBytes(StandardCharsets.UTF_8)));
            return "NAP-" + formato + "-" + hex.substring(0, 12).toUpperCase(Locale.ROOT);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 indisponivel", e);
        }
    }

    public Map<String, Integer> estadoBuffers() {
        int est;
        int rt;
        synchronized (bufferEstatico) { est = bufferEstatico.size(); }
        synchronized (bufferTempoReal) { rt = bufferTempoReal.size(); }
        return Map.of("ESTATICO", est, "TEMPO_REAL", rt);
    }
}

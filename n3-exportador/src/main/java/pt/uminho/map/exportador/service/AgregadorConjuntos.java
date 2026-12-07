package pt.uminho.map.exportador.service;

import org.springframework.stereotype.Component;
import pt.uminho.map.exportador.model.ConjuntoExportacao;
import pt.uminho.map.exportador.model.RegistoValido;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AgregadorConjuntos {

    private static final int LIMITE_REGISTOS_NETEX = 500;
    private static final Duration TIMEOUT_NETEX = Duration.ofSeconds(30);
    private static final Duration TIMEOUT_SIRI = Duration.ofSeconds(5);

    private static class BufferConjunto {
        final String autoridadeId;
        final String formatoDestino;
        final Instant criadoEm = Instant.now();
        final List<RegistoValido> registos = new ArrayList<>();

        BufferConjunto(String autoridadeId, String formatoDestino) {
            this.autoridadeId = autoridadeId;
            this.formatoDestino = formatoDestino;
        }
    }

    private final Map<String, BufferConjunto> buffers = new ConcurrentHashMap<>();

    public synchronized Optional<ConjuntoExportacao> adicionar(RegistoValido registo) {
        String formato = "TEMPO_REAL".equalsIgnoreCase(registo.tipoDados()) ? "SIRI" : "NeTEx";
        String chave = registo.autoridadeId() + "::" + formato;

        BufferConjunto buffer = buffers.computeIfAbsent(chave, k -> new BufferConjunto(registo.autoridadeId(), formato));
        buffer.registos.add(registo);

        if ("NeTEx".equals(formato) && buffer.registos.size() >= LIMITE_REGISTOS_NETEX) {
            buffers.remove(chave);
            return Optional.of(ConjuntoExportacao.criar(buffer.autoridadeId, buffer.formatoDestino, buffer.registos));
        }
        return Optional.empty();
    }

    public synchronized List<ConjuntoExportacao> fecharExpirados() {
        List<ConjuntoExportacao> fechados = new ArrayList<>();
        Instant agora = Instant.now();

        for (Map.Entry<String, BufferConjunto> entry : List.copyOf(buffers.entrySet())) {
            BufferConjunto buffer = entry.getValue();
            Duration limite = "SIRI".equals(buffer.formatoDestino) ? TIMEOUT_SIRI : TIMEOUT_NETEX;

            if (!buffer.registos.isEmpty() && Duration.between(buffer.criadoEm, agora).compareTo(limite) >= 0) {
                buffers.remove(entry.getKey());
                fechados.add(ConjuntoExportacao.criar(buffer.autoridadeId, buffer.formatoDestino, buffer.registos));
            }
        }
        return fechados;
    }
}
package pt.uminho.map.exportador.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;
import pt.uminho.map.exportador.model.ConjuntoExportacao;
import pt.uminho.map.exportador.model.ItemFilaReenvio;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class FilaReenvioPersistente {

    private static final Path FICHEIRO_FILA = Paths.get("data", "map-export-nap-retry.json");

    private final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private final Map<String, ItemFilaReenvio> fila = new ConcurrentHashMap<>();

    @PostConstruct
    public void carregarDoDisco() {
        try {
            if (Files.exists(FICHEIRO_FILA)) {
                Map<String, ItemFilaReenvio> guardados = mapper.readValue(
                        FICHEIRO_FILA.toFile(),
                        new TypeReference<>() {}
                );
                fila.putAll(guardados);
                System.out.println("[Fila Reenvio NAP] Recuperados " + fila.size() + " conjuntos pendentes do disco.");
            }
        } catch (Exception e) {
            System.err.println("[Fila Reenvio NAP] Aviso ao ler fila persistente: " + e.getMessage());
        }
    }

    public synchronized void enfileirarOuAtualizar(ConjuntoExportacao conjunto, String payloadXml, String erro) {
        ItemFilaReenvio anterior = fila.get(conjunto.idConjunto());
        int tentativas = (anterior == null) ? 1 : anterior.tentativas() + 1;

        ItemFilaReenvio atualizado = new ItemFilaReenvio(
                conjunto.comEstado("PENDENTE_REENVIO"),
                payloadXml,
                tentativas,
                erro,
                Instant.now().toString()
        );
        fila.put(conjunto.idConjunto(), atualizado);
        persistirNoDisco();
    }

    public synchronized void remover(String idConjunto) {
        if (fila.remove(idConjunto) != null) {
            persistirNoDisco();
        }
    }

    public List<ItemFilaReenvio> listarPendentes() {
        return List.copyOf(fila.values());
    }

    public int tamanho() {
        return fila.size();
    }

    private void persistirNoDisco() {
        try {
            Files.createDirectories(FICHEIRO_FILA.getParent());
            mapper.writeValue(FICHEIRO_FILA.toFile(), fila);
        } catch (Exception e) {
            System.err.println("[Fila Reenvio NAP] Erro ao gravar fila em disco: " + e.getMessage());
        }
    }
}
package pt.uminho.map.exportador.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.uminho.map.exportador.model.ConjuntoExportacao;
import pt.uminho.map.exportador.model.RegistoValido;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ExportadorNapService {

    private final AgregadorConjuntos agregador;
    private final Map<String, ConjuntoExportacao> estadoExportacao = new ConcurrentHashMap<>();

    public ExportadorNapService(AgregadorConjuntos agregador) {
        this.agregador = agregador;
    }

    public void receberRegistoValido(RegistoValido registo) {
        agregador.adicionar(registo).ifPresent(this::processarConjuntoFechado);
    }

    @Scheduled(fixedRate = 2000)
    public void verificarTimeouts() {
        List<ConjuntoExportacao> expirados = agregador.fecharExpirados();
        for (ConjuntoExportacao conjunto : expirados) {
            processarConjuntoFechado(conjunto);
        }
    }

    private void processarConjuntoFechado(ConjuntoExportacao conjunto) {
        estadoExportacao.put(conjunto.idConjunto(), conjunto);
        System.out.println("[Exportador NAP] Conjunto fechado pronto para envio: "
                + conjunto.idConjunto() + " (" + conjunto.formatoDestino()
                + ", " + conjunto.registos().size() + " registos)");
    }

    public Map<String, ConjuntoExportacao> listarEstados() {
        return Map.copyOf(estadoExportacao);
    }
}
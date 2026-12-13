package pt.uminho.map.exportador.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.uminho.map.exportador.adapter.AdaptadorFormatoNap;
import pt.uminho.map.exportador.adapter.RegistryAdaptadoresNap;
import pt.uminho.map.exportador.model.ConjuntoExportacao;
import pt.uminho.map.exportador.model.RegistoValido;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ExportadorNapService {

    private final AgregadorConjuntos agregador;
    private final RegistryAdaptadoresNap registryAdaptadores;
    private final Map<String, ConjuntoExportacao> estadoExportacao = new ConcurrentHashMap<>();
    private final Map<String, String> payloadsGerados = new ConcurrentHashMap<>();

    public ExportadorNapService(AgregadorConjuntos agregador, RegistryAdaptadoresNap registryAdaptadores) {
        this.agregador = agregador;
        this.registryAdaptadores = registryAdaptadores;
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

    public String converterConjunto(ConjuntoExportacao conjunto) {
        AdaptadorFormatoNap adaptador = registryAdaptadores.obter(conjunto.formatoDestino());
        return adaptador.adaptar(conjunto);
    }

    private void processarConjuntoFechado(ConjuntoExportacao conjunto) {
        String payloadXml = converterConjunto(conjunto);
        estadoExportacao.put(conjunto.idConjunto(), conjunto);
        payloadsGerados.put(conjunto.idConjunto(), payloadXml);

        System.out.println("[Exportador NAP] Conjunto convertido para " + conjunto.formatoDestino()
                + ": " + conjunto.idConjunto() + " (" + conjunto.registos().size() + " registos)");
    }

    public Map<String, ConjuntoExportacao> listarEstados() {
        return Map.copyOf(estadoExportacao);
    }

    public String obterPayloadGerado(String idConjunto) {
        return payloadsGerados.get(idConjunto);
    }
}
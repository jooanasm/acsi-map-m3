package pt.uminho.map.exportador.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.uminho.map.exportador.adapter.AdaptadorFormatoNap;
import pt.uminho.map.exportador.adapter.RegistryAdaptadoresNap;
import pt.uminho.map.exportador.model.ConjuntoExportacao;
import pt.uminho.map.exportador.model.ItemFilaReenvio;
import pt.uminho.map.exportador.model.RegistoValido;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ExportadorNapService {

    private final AgregadorConjuntos agregador;
    private final RegistryAdaptadoresNap registryAdaptadores;
    private final ClienteNapHttp clienteNap;
    private final FilaReenvioPersistente filaReenvio;

    private final Map<String, ConjuntoExportacao> estadoExportacao = new ConcurrentHashMap<>();
    private final Map<String, String> payloadsGerados = new ConcurrentHashMap<>();

    public ExportadorNapService(
            AgregadorConjuntos agregador,
            RegistryAdaptadoresNap registryAdaptadores,
            ClienteNapHttp clienteNap,
            FilaReenvioPersistente filaReenvio) {
        this.agregador = agregador;
        this.registryAdaptadores = registryAdaptadores;
        this.clienteNap = clienteNap;
        this.filaReenvio = filaReenvio;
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
        payloadsGerados.put(conjunto.idConjunto(), payloadXml);

        // Regra do M3: gravar estado pendente antes do envio externo
        estadoExportacao.put(conjunto.idConjunto(), conjunto.comEstado("PENDENTE"));
        tentarEnvioParaNap(conjunto, payloadXml);
    }

    private void tentarEnvioParaNap(ConjuntoExportacao conjunto, String payloadXml) {
        try {
            clienteNap.enviar(conjunto, payloadXml);
            ConjuntoExportacao exportado = conjunto.comEstado("EXPORTADO");
            estadoExportacao.put(conjunto.idConjunto(), exportado);
            filaReenvio.remover(conjunto.idConjunto());

            System.out.println("[Exportador NAP] Conjunto EXPORTADO com sucesso (" + conjunto.formatoDestino()
                    + "): " + conjunto.idConjunto());
        } catch (Exception e) {
            ConjuntoExportacao pendente = conjunto.comEstado("PENDENTE_REENVIO");
            estadoExportacao.put(conjunto.idConjunto(), pendente);
            filaReenvio.enfileirarOuAtualizar(pendente, payloadXml, e.getMessage());

            System.err.println("[Exportador NAP] Falha ao contactar NAP. Conjunto guardado em map.export.nap.retry: "
                    + conjunto.idConjunto() + " | Motivo: " + e.getMessage());
        }
    }

    // Reenvio automático a cada 30 segundos (garante reenvio em <= 5 minutos após o NAP voltar)
    @Scheduled(fixedDelay = 30000, initialDelay = 30000)
    public void processarFilaReenvio() {
        List<ItemFilaReenvio> pendentes = filaReenvio.listarPendentes();
        if (pendentes.isEmpty()) {
            return;
        }

        System.out.println("[Exportador NAP] A reenviar " + pendentes.size() + " conjunto(s) da fila map.export.nap.retry...");
        for (ItemFilaReenvio item : pendentes) {
            tentarEnvioParaNap(item.conjunto(), item.payloadXml());
        }
    }

    public Map<String, ConjuntoExportacao> listarEstados() {
        return Map.copyOf(estadoExportacao);
    }

    public String obterPayloadGerado(String idConjunto) {
        return payloadsGerados.get(idConjunto);
    }

    public List<ItemFilaReenvio> listarFilaReenvio() {
        return filaReenvio.listarPendentes();
    }
}
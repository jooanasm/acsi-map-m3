package pt.uminho.map.distribuicao.exportacao;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pt.uminho.map.distribuicao.model.ConjuntoExportacao;

import java.util.List;

/**
 * Exportador NAP ({O.3.0.1.c} / UC.3.0.3 e UC.3.0.4).
 * Garante entrega sem perdas nem duplicados (REQ-RE03 / RNF04 / DC9):
 * em caso de indisponibilidade (HTTP 503 / timeout), retem em conjuntos_exportacao ({O.3.0.4.d})
 * e publica em CH4 (map.export.nap.retry), reenviando com o mesmo conjuntoId ate confirmacao.
 */
@Service
public class ExportadorNapService {

    private static final Logger log = LoggerFactory.getLogger(ExportadorNapService.class);

    private final RepositorioExportacao repositorioExportacao;
    private final ClienteNapHttp clienteNap;
    private final ProducerTemplate producerTemplate;
    private final ObjectMapper objectMapper;

    public ExportadorNapService(
            RepositorioExportacao repositorioExportacao,
            ClienteNapHttp clienteNap,
            ProducerTemplate producerTemplate,
            ObjectMapper objectMapper) {
        this.repositorioExportacao = repositorioExportacao;
        this.clienteNap = clienteNap;
        this.producerTemplate = producerTemplate;
        this.objectMapper = objectMapper;
    }

    public ConjuntoExportacao exportar(ConjuntoExportacao conjunto) {
        int tentativaAtual = conjunto.tentativas() + 1;
        try {
            repositorioExportacao.guardarOuAtualizar(conjunto);
        } catch (Exception e) {
            log.warn("[N3-EXPORTADOR] Falha ao pre-registar conjunto {}: {}", conjunto.conjuntoId(), e.getMessage());
        }

        ClienteNapHttp.ResultadoEnvioNap resultado = clienteNap.enviarConjunto(conjunto);
        if (resultado.confirmado()) {
            ConjuntoExportacao confirmado = conjunto.marcarConfirmado(tentativaAtual);
            persistirSeguro(confirmado);
            log.info("[N3-EXPORTADOR] Conjunto {} ({}, {} registos) confirmado pelo NAP: {}",
                    confirmado.conjuntoId(), confirmado.formato(), confirmado.totalRegistos(), resultado.detalhe());
            return confirmado;
        }

        ConjuntoExportacao retido = conjunto.marcarFalhaRetry(tentativaAtual, resultado.detalhe());
        persistirSeguro(retido);
        publicarFilaRetry(retido);
        log.warn("[N3-EXPORTADOR] NAP indisponivel para conjunto {} (tentativa {}): {} -> retido em CH4/BD",
                retido.conjuntoId(), tentativaAtual, resultado.detalhe());
        return retido;
    }

    @Scheduled(fixedDelayString = "${map.nap.retry-interval-ms:5000}")
    public void processarFilaRetry() {
        List<ConjuntoExportacao> pendentes;
        try {
            pendentes = repositorioExportacao.listarPendentesRetry();
        } catch (Exception e) {
            log.debug("[N3-RETRY] Nao foi possivel consultar conjuntos pendentes: {}", e.getMessage());
            return;
        }
        if (pendentes.isEmpty()) {
            return;
        }
        log.info("[N3-RETRY] A tentar reenvio de {} conjunto(s) retido(s) para o NAP", pendentes.size());
        for (ConjuntoExportacao conjunto : pendentes) {
            exportar(conjunto);
        }
    }

    private void persistirSeguro(ConjuntoExportacao c) {
        try {
            repositorioExportacao.guardarOuAtualizar(c);
        } catch (Exception e) {
            log.error("[N3-EXPORTADOR] Erro ao persistir estado {} do conjunto {}: {}",
                    c.estadoEnvio(), c.conjuntoId(), e.getMessage());
        }
    }

    private void publicarFilaRetry(ConjuntoExportacao c) {
        try {
            String json = objectMapper.writeValueAsString(c);
            producerTemplate.sendBodyAndHeader("direct:publicar-nap-retry", json, KafkaConstants.KEY, c.conjuntoId());
        } catch (Exception e) {
            log.error("[N3-EXPORTADOR] Erro ao publicar conjunto {} em map.export.nap.retry: {}",
                    c.conjuntoId(), e.getMessage());
        }
    }
}

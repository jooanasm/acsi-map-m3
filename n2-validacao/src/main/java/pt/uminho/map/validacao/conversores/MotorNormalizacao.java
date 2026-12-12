package pt.uminho.map.validacao.conversores;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;
import pt.uminho.map.validacao.model.ValidacaoException;

/**
 * Filter 1: Motor de Normalizacao ({O.2.0.1.c} / UC.2.0.1 / Message Translator).
 */
@Service
public class MotorNormalizacao {

    private static final Logger log = LoggerFactory.getLogger(MotorNormalizacao.class);

    private final RegistryConversores registry;

    public MotorNormalizacao(RegistryConversores registry) {
        this.registry = registry;
    }

    public RegistoCanonico normalizar(RegistoBruto bruto) {
        return normalizarComRastreio(bruto).registoCanonico();
    }

    public ResultadoNormalizacao normalizarComRastreio(RegistoBruto bruto) {
        if (bruto == null) {
            throw new ValidacaoException("NORMALIZACAO", "NORM-002", "payloadBruto", "RegistoBruto nulo");
        }
        long t0 = System.nanoTime();
        ConversorFormato conversor = registry.obter(bruto.idFonte(), bruto.formato());
        String formatoEfetivo = conversor.getFormatoSuportado();
        String simpleName = conversor.getClass().getSimpleName();
        String nomeConversor = (simpleName != null && !simpleName.isBlank())
                ? simpleName
                : ("Conversor[" + formatoEfetivo + "]");
        try {
            RegistoCanonico canonico = conversor.converter(bruto);
            double duracaoMs = Math.round(((System.nanoTime() - t0) / 1_000_000.0) * 1000.0) / 1000.0;
            log.info("[N2-NORMALIZACAO] {O.2.0.1.c} id={} fonte={} formato={} conversor={} -> tipoFluxo={} linha={} ({} ms)",
                    canonico.idRegisto(), canonico.idFonte(), formatoEfetivo, nomeConversor,
                    canonico.tipoFluxo(), canonico.linhaId(), duracaoMs);
            return new ResultadoNormalizacao(canonico, formatoEfetivo, nomeConversor, duracaoMs);
        } catch (ValidacaoException ve) {
            log.warn("[N2-NORMALIZACAO] {O.2.0.1.c} Falha {} em fonte={} formato={} conversor={}: {}",
                    ve.getCodigoRegra(), bruto.idFonte(), formatoEfetivo, nomeConversor, ve.getMessage());
            throw ve;
        } catch (Exception e) {
            log.warn("[N2-NORMALIZACAO] {O.2.0.1.c} Erro NORM-002 em fonte={} formato={} conversor={}: {}",
                    bruto.idFonte(), formatoEfetivo, nomeConversor, e.getMessage());
            throw new ValidacaoException(
                    "NORMALIZACAO",
                    "NORM-002",
                    "payloadBruto",
                    "Erro na conversao (" + formatoEfetivo + " via " + nomeConversor + "): " + e.getMessage()
            );
        }
    }
}

package pt.uminho.map.validacao.conversores;

import org.springframework.stereotype.Service;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;
import pt.uminho.map.validacao.model.ValidacaoException;

/**
 * Filter 1: Motor de Normalizacao ({O.2.0.1.c} / UC.2.0.1 / Message Translator).
 */
@Service
public class MotorNormalizacao {

    private final RegistryConversores registry;

    public MotorNormalizacao(RegistryConversores registry) {
        this.registry = registry;
    }

    public RegistoCanonico normalizar(RegistoBruto bruto) {
        if (bruto == null) {
            throw new ValidacaoException("NORMALIZACAO", "NORM-002", "payloadBruto", "RegistoBruto nulo");
        }
        ConversorFormato conversor = registry.obter(bruto.idFonte(), bruto.formato());
        try {
            return conversor.converter(bruto);
        } catch (ValidacaoException ve) {
            throw ve;
        } catch (Exception e) {
            throw new ValidacaoException(
                    "NORMALIZACAO",
                    "NORM-002",
                    "payloadBruto",
                    "Erro na conversao (" + bruto.formato() + "): " + e.getMessage()
            );
        }
    }
}

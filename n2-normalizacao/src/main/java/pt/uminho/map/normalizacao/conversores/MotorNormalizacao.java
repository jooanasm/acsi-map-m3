package pt.uminho.map.normalizacao.conversores;

import org.springframework.stereotype.Service;
import pt.uminho.map.normalizacao.model.RegistoBruto;
import pt.uminho.map.normalizacao.model.RegistoCanonico;

import java.util.List;

@Service
public class MotorNormalizacao {

    private final RegistryConversores registry;

    public MotorNormalizacao(RegistryConversores registry) {
        this.registry = registry;
    }

    public List<RegistoCanonico> normalizar(RegistoBruto bruto) throws Exception {
        ConversorFormato conversor = registry.obter(bruto.formato());
        return conversor.converter(bruto);
    }
}
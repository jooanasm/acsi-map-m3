package pt.uminho.map.validacao.validacao;

import org.springframework.stereotype.Service;
import pt.uminho.map.validacao.config.CacheConfiguracao;
import pt.uminho.map.validacao.config.RegraConfig;
import pt.uminho.map.validacao.model.RegistoCanonico;

import java.util.Comparator;
import java.util.List;

/**
 * Filter 2: Motor de Validacao Sintatica ({O.2.0.2.c} / UC.2.0.2).
 * Stateless; executa todas as estrategias SINTATICA ativas em CacheConfiguracao.
 */
@Service
public class MotorValidacaoSintatica {

    private final List<RegraValidacaoStrategy> estrategias;
    private final CacheConfiguracao cacheConfiguracao;

    public MotorValidacaoSintatica(List<RegraValidacaoStrategy> todasEstrategias, CacheConfiguracao cacheConfiguracao) {
        this.estrategias = todasEstrategias.stream()
                .filter(e -> "SINTATICA".equalsIgnoreCase(e.getTipoRegra()))
                .sorted(Comparator.comparing(RegraValidacaoStrategy::getCodigoRegra))
                .toList();
        this.cacheConfiguracao = cacheConfiguracao;
    }

    public RegistoCanonico validar(RegistoCanonico registo) {
        for (RegraValidacaoStrategy estrategia : estrategias) {
            RegraConfig cfg = cacheConfiguracao.obterRegra(estrategia.getCodigoRegra()).orElse(null);
            if (cfg != null && cfg.aplicaSeA(registo.tipoFluxo())) {
                estrategia.validar(registo, cfg);
            }
        }
        return registo;
    }
}

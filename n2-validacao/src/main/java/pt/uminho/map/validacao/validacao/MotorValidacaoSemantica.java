package pt.uminho.map.validacao.validacao;

import org.springframework.stereotype.Service;
import pt.uminho.map.validacao.config.CacheConfiguracao;
import pt.uminho.map.validacao.config.RegraConfig;
import pt.uminho.map.validacao.model.RegistoCanonico;

import java.util.Comparator;
import java.util.List;

/**
 * Filter 3: Motor de Validacao Semantica ({O.2.0.3.c} / UC.2.0.3 + UC.2.0.4).
 * Stateless; executa todas as estrategias SEMANTICA ativas em CacheConfiguracao e marca o registo como VALIDO.
 */
@Service
public class MotorValidacaoSemantica {

    private final List<RegraValidacaoStrategy> estrategias;
    private final CacheConfiguracao cacheConfiguracao;

    public MotorValidacaoSemantica(List<RegraValidacaoStrategy> todasEstrategias, CacheConfiguracao cacheConfiguracao) {
        this.estrategias = todasEstrategias.stream()
                .filter(e -> "SEMANTICA".equalsIgnoreCase(e.getTipoRegra()))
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
        return registo.marcarValido();
    }
}

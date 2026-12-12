package pt.uminho.map.validacao.conversores;

import org.springframework.stereotype.Component;
import pt.uminho.map.validacao.config.CacheConfiguracao;
import pt.uminho.map.validacao.model.ValidacaoException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Padrao Registry (DC5 / PR #20) integrado com configuracao dinamica ({O.5.0.1.d} / RNF08).
 */
@Component
public class RegistryConversores {

    private final Map<String, ConversorFormato> conversores = new ConcurrentHashMap<>();
    private final CacheConfiguracao cacheConfiguracao;

    public RegistryConversores(List<ConversorFormato> listaConversores, CacheConfiguracao cacheConfiguracao) {
        this.cacheConfiguracao = cacheConfiguracao;
        for (ConversorFormato conversor : listaConversores) {
            registar(conversor);
        }
    }

    public final void registar(ConversorFormato conversor) {
        conversores.put(conversor.getFormatoSuportado().toUpperCase(Locale.ROOT), conversor);
    }

    public ConversorFormato obter(String idFonte, String formato) {
        String chaveFormato = (formato != null && !formato.isBlank())
                ? formato.trim().toUpperCase(Locale.ROOT)
                : cacheConfiguracao.obterConversorPorFonte(idFonte).orElse(null);

        if (chaveFormato == null || chaveFormato.isBlank()) {
            throw new ValidacaoException("NORMALIZACAO", "NORM-001", "formato",
                    "Formato nao especificado nem configurado para a fonte " + idFonte);
        }

        ConversorFormato conversor = conversores.get(chaveFormato);
        if (conversor == null) {
            throw new ValidacaoException("NORMALIZACAO", "NORM-001", "formato",
                    "Formato nao suportado pelo Registry: " + chaveFormato);
        }
        return conversor;
    }

    public List<String> listarFormatosSuportados() {
        return conversores.keySet().stream().sorted().toList();
    }
}

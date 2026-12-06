package pt.uminho.map.normalizacao.conversores;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class RegistryConversores {

    private final Map<String, ConversorFormato> conversores = new HashMap<>();

    public RegistryConversores() {
        registar(new ConversorCsv());
        registar(new ConversorJson());
        registar(new ConversorSimulador());
    }

    @Autowired
    public RegistryConversores(List<ConversorFormato> listaConversores) {
        for (ConversorFormato conversor : listaConversores) {
            registar(conversor);
        }
    }

    public final void registar(ConversorFormato conversor) {
        conversores.put(conversor.getFormatoSuportado().toUpperCase(Locale.ROOT), conversor);
    }

    public ConversorFormato obter(String formato) {
        if (formato == null) {
            throw new IllegalArgumentException("Formato de dados não especificado.");
        }
        ConversorFormato conversor = conversores.get(formato.toUpperCase(Locale.ROOT));
        if (conversor == null) {
            throw new UnsupportedOperationException("Formato não suportado pelo Registry: " + formato);
        }
        return conversor;
    }
}
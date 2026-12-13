package pt.uminho.map.exportador.adapter;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class RegistryAdaptadoresNap {

    private final Map<String, AdaptadorFormatoNap> adaptadores = new HashMap<>();

    public RegistryAdaptadoresNap() {
        registar(new AdaptadorNetex());
        registar(new AdaptadorSiri());
    }

    @Autowired
    public RegistryAdaptadoresNap(List<AdaptadorFormatoNap> listaAdaptadores) {
        for (AdaptadorFormatoNap adaptador : listaAdaptadores) {
            registar(adaptador);
        }
    }

    public final void registar(AdaptadorFormatoNap adaptador) {
        adaptadores.put(adaptador.getFormatoDestino().toUpperCase(Locale.ROOT), adaptador);
    }

    public AdaptadorFormatoNap obter(String formatoDestino) {
        if (formatoDestino == null) {
            throw new IllegalArgumentException("Formato de destino NAP não especificado.");
        }
        AdaptadorFormatoNap adaptador = adaptadores.get(formatoDestino.toUpperCase(Locale.ROOT));
        if (adaptador == null) {
            throw new UnsupportedOperationException("Adapter NAP não encontrado para: " + formatoDestino);
        }
        return adaptador;
    }
}
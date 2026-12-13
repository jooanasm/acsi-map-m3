package pt.uminho.map.exportador.adapter;

import pt.uminho.map.exportador.model.ConjuntoExportacao;

public interface AdaptadorFormatoNap {
    String getFormatoDestino();
    String adaptar(ConjuntoExportacao conjunto);
}
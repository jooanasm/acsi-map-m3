package pt.uminho.map.distribuicao.conversores;

import pt.uminho.map.distribuicao.model.RegistoCanonico;

import java.util.List;

/**
 * Padrao GoF Adapter (DC4 / RA2 / UC.3.0.2): isola a conversao do Esquema Canonico Unico
 * para os formatos regulamentares do NAP (NeTEx e SIRI minimos).
 */
public interface ConversorNapAdapter {
    String getFormatoSaida();
    String getTipoFluxoSuportado();
    String getVersaoSchema();
    String converter(String conjuntoId, List<RegistoCanonico> registos);
}

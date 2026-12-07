package pt.uminho.map.validacao.conversores;

import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;

public interface ConversorFormato {
    String getFormatoSuportado();
    RegistoCanonico converter(RegistoBruto bruto) throws Exception;
}

package pt.uminho.map.normalizacao.conversores;

import pt.uminho.map.normalizacao.model.RegistoBruto;
import pt.uminho.map.normalizacao.model.RegistoCanonico;
import java.util.List;

public interface ConversorFormato {
    String getFormatoSuportado();
    List<RegistoCanonico> converter(RegistoBruto bruto) throws Exception;
}
package pt.uminho.map.validacao.validacao;

import pt.uminho.map.validacao.config.RegraConfig;
import pt.uminho.map.validacao.model.RegistoCanonico;

/**
 * Padrao GoF Strategy para regras de validacao sintatica e semantica configuraveis (DC6 / REQ-F03).
 */
public interface RegraValidacaoStrategy {
    String getCodigoRegra();
    String getTipoRegra();
    void validar(RegistoCanonico registo, RegraConfig config);
}

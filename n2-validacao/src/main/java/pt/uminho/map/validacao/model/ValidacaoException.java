package pt.uminho.map.validacao.model;

/**
 * Excecao de qualidade controlada para desvio limpo via Dead-Letter Channel (DC7 / map.rejected).
 */
public class ValidacaoException extends RuntimeException {

    private final String faseFalha;
    private final String codigoRegra;
    private final String campoAfetado;

    public ValidacaoException(String faseFalha, String codigoRegra, String campoAfetado, String motivoTecnico) {
        super(motivoTecnico);
        this.faseFalha = faseFalha;
        this.codigoRegra = codigoRegra;
        this.campoAfetado = campoAfetado;
    }

    public String getFaseFalha() {
        return faseFalha;
    }

    public String getCodigoRegra() {
        return codigoRegra;
    }

    public String getCampoAfetado() {
        return campoAfetado;
    }
}

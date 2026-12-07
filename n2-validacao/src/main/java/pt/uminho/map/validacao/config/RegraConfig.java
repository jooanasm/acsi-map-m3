package pt.uminho.map.validacao.config;

public record RegraConfig(
        String codigoRegra,
        String tipoRegra,
        String tipoFluxoAlvo,
        String campoAlvo,
        String expressaoCondicao,
        String parametrosJson,
        String mensagemNaoTecnica,
        boolean ativa
) {
    public boolean aplicaSeA(String tipoFluxo) {
        return ativa && ("AMBOS".equalsIgnoreCase(tipoFluxoAlvo)
                || tipoFluxoAlvo.equalsIgnoreCase(tipoFluxo));
    }
}

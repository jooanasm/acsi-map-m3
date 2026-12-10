package pt.uminho.map.painel.painel;

public record Iso19157Scorecard(
        double completude,
        long falhasCompletude,
        double conformidadeFormato,
        long falhasFormato,
        double consistenciaLogica,
        long falhasLogica,
        double exatidaoPosicional,
        long falhasPosicional,
        long totalAvaliados
) {
    public static double calcularTaxaDimensao(long totalAvaliados, long falhas) {
        if (totalAvaliados <= 0) {
            return 100.0;
        }
        long conformes = Math.max(0L, totalAvaliados - Math.max(0L, falhas));
        return Math.round((conformes * 10000.0) / totalAvaliados) / 100.0;
    }
}

package pt.uminho.map.painel.painel;

public record ResumoQualidade(
        String ambitoAutoridade,
        long totalAceites,
        long totalRejeitados,
        double taxaValidade,
        long totalExportadosNAP,
        long conjuntosPendentesRetry
) {
    public static double calcularTaxa(long aceites, long rejeitados) {
        long total = aceites + rejeitados;
        if (total == 0) {
            return 100.0;
        }
        return Math.round((aceites * 10000.0) / total) / 100.0;
    }
}

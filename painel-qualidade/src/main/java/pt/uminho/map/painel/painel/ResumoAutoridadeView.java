package pt.uminho.map.painel.painel;

public record ResumoAutoridadeView(
        String autoridadeId,
        long totalAceites,
        long totalRejeitados,
        long totalRegistos,
        double taxaValidade
) {}

package pt.uminho.map.painel.painel;

public record ResumoMotivoView(
        String codigoRegra,
        String rotulo,
        long total,
        double percentagem
) {}

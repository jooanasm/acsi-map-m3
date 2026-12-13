package pt.uminho.map.exportador.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

public record ConjuntoExportacao(
        String idConjunto,
        String autoridadeId,
        String formatoDestino, // "NeTEx" ou "SIRI"
        List<RegistoValido> registos,
        String timestampFecho,
        String estado // "PENDENTE", "EXPORTADO", "FALHADO"
) {
    public static ConjuntoExportacao criar(String autoridadeId, String formatoDestino, List<RegistoValido> registos) {
        String idDeterministico = gerarIdConjunto(autoridadeId, formatoDestino, registos);
        return new ConjuntoExportacao(
                idDeterministico,
                autoridadeId,
                formatoDestino,
                List.copyOf(registos),
                Instant.now().toString(),
                "PENDENTE"
        );
    }

    private static String gerarIdConjunto(String autoridadeId, String formatoDestino, List<RegistoValido> registos) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            StringBuilder base = new StringBuilder(autoridadeId).append("|").append(formatoDestino);
            for (RegistoValido r : registos) {
                base.append("|").append(r.idRegisto());
            }
            byte[] hash = md.digest(base.toString().getBytes(StandardCharsets.UTF_8));
            return "CONJ-" + HexFormat.of().formatHex(hash).substring(0, 16).toUpperCase();
        } catch (Exception e) {
            throw new RuntimeException("Erro ao gerar idConjunto SHA-256", e);
        }
    }
}
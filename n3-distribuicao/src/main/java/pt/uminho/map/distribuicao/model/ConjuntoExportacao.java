package pt.uminho.map.distribuicao.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.List;

/**
 * Contrato v1.0 ConjuntoExportacao (conjunto-exportacao.schema.json / M05: conjuntoId oficial).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ConjuntoExportacao(
        String conjuntoId,
        String autoridadeId,
        String formato,
        String tipoFluxo,
        String versaoSchema,
        int totalRegistos,
        List<String> idsRegistos,
        String payloadFormatado,
        int tentativas,
        String estadoEnvio,
        String ultimoErro,
        String timestampGeracao,
        String timestampConfirmacao
) {
    public ConjuntoExportacao marcarConfirmado(int novasTentativas) {
        return new ConjuntoExportacao(
                conjuntoId, autoridadeId, formato, tipoFluxo, versaoSchema,
                totalRegistos, idsRegistos, payloadFormatado,
                novasTentativas, "CONFIRMADO", null,
                timestampGeracao, Instant.now().toString()
        );
    }

    public ConjuntoExportacao marcarFalhaRetry(int novasTentativas, String erro) {
        return new ConjuntoExportacao(
                conjuntoId, autoridadeId, formato, tipoFluxo, versaoSchema,
                totalRegistos, idsRegistos, payloadFormatado,
                novasTentativas, "FALHA_RETRY", erro,
                timestampGeracao, null
        );
    }
}

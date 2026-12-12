package pt.uminho.map.painel.painel;

public record RegistoTransformacaoView(
        String idRegisto,
        String idLote,
        String autoridadeId,
        String tipoFluxo,
        String formatoEntrada,
        String conversorUsado,
        Double duracaoNormalizacaoMs,
        Double duracaoPipelineMs,
        boolean payloadBrutoOriginal,
        String estado,
        String linhaId,
        String codigoRegra,
        String faseFalha,
        String motivoNaoTecnico,
        String timestamp,
        String payloadBruto,
        String payloadCanonico,
        boolean filtro1NormalizacaoOk,
        boolean filtro2SintaticaOk,
        boolean filtro3SemanticaOk,
        String formatoNap,
        String payloadNap,
        String estadoExportacaoNap
) {}

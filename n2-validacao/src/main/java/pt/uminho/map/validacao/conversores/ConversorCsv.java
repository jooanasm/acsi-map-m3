package pt.uminho.map.validacao.conversores;

import org.springframework.stereotype.Component;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;

/**
 * Conversor CSV incorporado do PR #20 (T12) e adaptado ao Contrato v1.0 (registo individual pos-Splitter).
 * Colunas: autoridadeId,linhaId,viagemId,paragemId,horaPartida,horaChegada,latitude,longitude
 */
@Component
public class ConversorCsv implements ConversorFormato {

    @Override
    public String getFormatoSuportado() {
        return "CSV";
    }

    @Override
    public RegistoCanonico converter(RegistoBruto bruto) {
        if (bruto.payloadBruto() == null || bruto.payloadBruto().isBlank()) {
            throw new IllegalArgumentException("Payload CSV vazio");
        }
        String linha = bruto.payloadBruto().trim();
        String[] cols = linha.split(",", -1);
        if (cols.length < 8) {
            throw new IllegalArgumentException("Linha CSV com colunas insuficientes (" + cols.length + " < 8)");
        }

        String autoridadeCol = vazioParaNull(cols[0]);
        String autoridade = (bruto.autoridadeId() != null && !bruto.autoridadeId().isBlank())
                ? bruto.autoridadeId()
                : (autoridadeCol != null ? autoridadeCol : bruto.autoridadeEfetiva());

        String linhaId = vazioParaNull(cols[1]);
        String viagemId = vazioParaNull(cols[2]);
        String paragemId = vazioParaNull(cols[3]);
        String horaPartida = vazioParaNull(cols[4]);
        String horaChegada = vazioParaNull(cols[5]);
        Double lat = parseDoubleSeguro(cols[6]);
        Double lon = parseDoubleSeguro(cols[7]);

        return RegistoCanonico.criarEstatico(
                bruto.idRegisto(),
                bruto.idLote(),
                bruto.idFonte(),
                autoridade,
                linhaId,
                viagemId,
                paragemId,
                horaPartida,
                horaChegada,
                lat,
                lon,
                bruto.timestampRececao()
        );
    }

    private String vazioParaNull(String valor) {
        return (valor == null || valor.trim().isEmpty()) ? null : valor.trim();
    }

    private Double parseDoubleSeguro(String valor) {
        String limpo = vazioParaNull(valor);
        return limpo == null ? null : Double.parseDouble(limpo);
    }
}

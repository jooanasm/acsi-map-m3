package pt.uminho.map.normalizacao.conversores;

import org.springframework.stereotype.Component;
import pt.uminho.map.normalizacao.model.RegistoBruto;
import pt.uminho.map.normalizacao.model.RegistoCanonico;

import java.util.ArrayList;
import java.util.List;

@Component
public class ConversorCsv implements ConversorFormato {

    @Override
    public String getFormatoSuportado() {
        return "CSV";
    }

    @Override
    public List<RegistoCanonico> converter(RegistoBruto bruto) {
        List<RegistoCanonico> resultado = new ArrayList<>();
        String[] linhas = bruto.payloadBruto().split("\\R");

        for (String linha : linhas) {
            if (linha.isBlank() || linha.startsWith("autoridadeId,")) {
                continue;
            }
            String[] cols = linha.split(",", -1);
            if (cols.length < 8) {
                throw new IllegalArgumentException("Linha CSV com colunas insuficientes: " + linha);
            }

            String autoridade = vazioParaNull(cols[0]);
            String linhaId = vazioParaNull(cols[1]);
            String viagemId = vazioParaNull(cols[2]);
            String paragemId = vazioParaNull(cols[3]);
            String horaPartida = vazioParaNull(cols[4]);
            String horaChegada = vazioParaNull(cols[5]);
            Double lat = parseDoubleSeguro(cols[6]);
            Double lon = parseDoubleSeguro(cols[7]);

            resultado.add(RegistoCanonico.criar(
                    bruto.idRegisto(), bruto.idLote(),
                    autoridade != null ? autoridade : bruto.idFonte(),
                    linhaId, viagemId, paragemId, horaPartida, horaChegada, lat, lon
            ));
        }
        return resultado;
    }

    private String vazioParaNull(String valor) {
        return (valor == null || valor.trim().isEmpty()) ? null : valor.trim();
    }

    private Double parseDoubleSeguro(String valor) {
        String limpo = vazioParaNull(valor);
        return limpo == null ? null : Double.parseDouble(limpo);
    }
}
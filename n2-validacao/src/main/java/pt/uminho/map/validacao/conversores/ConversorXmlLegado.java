package pt.uminho.map.validacao.conversores;

import org.springframework.stereotype.Component;
import pt.uminho.map.validacao.model.RegistoBruto;
import pt.uminho.map.validacao.model.RegistoCanonico;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Conversor de prova de recombinacao (RNF08 / DC5) para formato XML legado.
 * Registado automaticamente no RegistryConversores via @Component sem alterar rotas nem outros servicos.
 */
@Component
public class ConversorXmlLegado implements ConversorFormato {

    @Override
    public String getFormatoSuportado() {
        return "XML-LEGADO-TESTE";
    }

    @Override
    public RegistoCanonico converter(RegistoBruto bruto) {
        if (bruto.payloadBruto() == null || bruto.payloadBruto().isBlank()) {
            throw new IllegalArgumentException("Payload XML legado vazio");
        }
        String xml = bruto.payloadBruto().trim();
        if (!xml.startsWith("<")) {
            throw new IllegalArgumentException("Payload XML legado invalido (nao inicia com '<')");
        }

        String autoridadeXml = extrairTag(xml, "autoridade");
        String autoridade = (bruto.autoridadeId() != null && !bruto.autoridadeId().isBlank())
                ? bruto.autoridadeId()
                : (autoridadeXml != null ? autoridadeXml : bruto.autoridadeEfetiva());

        String linhaId = extrairTag(xml, "linha");
        String viagemId = extrairTag(xml, "viagem");
        String paragemId = extrairTag(xml, "paragem");
        String horaPartida = extrairTag(xml, "partida");
        String horaChegada = extrairTag(xml, "chegada");
        Double lat = parseDoubleSeguro(extrairTag(xml, "lat"));
        Double lon = parseDoubleSeguro(extrairTag(xml, "lon"));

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

    private String extrairTag(String xml, String tag) {
        Pattern pattern = Pattern.compile("<" + tag + ">\\s*(.*?)\\s*</" + tag + ">", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher matcher = pattern.matcher(xml);
        if (!matcher.find()) {
            return null;
        }
        String valor = matcher.group(1).trim();
        return valor.isEmpty() ? null : valor;
    }

    private Double parseDoubleSeguro(String valor) {
        return valor == null ? null : Double.parseDouble(valor);
    }
}

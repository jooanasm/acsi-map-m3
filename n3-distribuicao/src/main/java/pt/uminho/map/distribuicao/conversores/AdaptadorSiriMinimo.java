package pt.uminho.map.distribuicao.conversores;

import org.springframework.stereotype.Component;
import pt.uminho.map.distribuicao.model.RegistoCanonico;

import java.time.Instant;
import java.util.List;

/**
 * Adaptador SIRI-VM minimo para eventos em tempo real (REQ-F04 / CONF-03 / RA2).
 */
@Component
public class AdaptadorSiriMinimo implements ConversorNapAdapter {

    @Override
    public String getFormatoSaida() {
        return "SIRI";
    }

    @Override
    public String getTipoFluxoSuportado() {
        return "TEMPO_REAL";
    }

    @Override
    public String getVersaoSchema() {
        return "2.0-min";
    }

    @Override
    public String converter(String conjuntoId, List<RegistoCanonico> registos) {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<Siri version=\"2.0-min\" xmlns=\"http://www.siri.org.uk/siri\">\n");
        xml.append("  <ServiceDelivery>\n");
        xml.append("    <ResponseTimestamp>").append(Instant.now()).append("</ResponseTimestamp>\n");
        xml.append("    <ProducerRef>MAP-MINHO</ProducerRef>\n");
        xml.append("    <VehicleMonitoringDelivery version=\"2.0-min\" id=\"").append(esc(conjuntoId)).append("\">\n");

        for (RegistoCanonico r : registos) {
            xml.append("      <VehicleActivity>\n");
            xml.append("        <RecordedAtTime>").append(esc(r.timestampEvento())).append("</RecordedAtTime>\n");
            xml.append("        <MonitoredVehicleJourney>\n");
            xml.append("          <OperatorRef>").append(esc(r.autoridadeId())).append("</OperatorRef>\n");
            xml.append("          <LineRef>").append(esc(r.linhaId())).append("</LineRef>\n");
            xml.append("          <VehicleRef>").append(esc(r.idVeiculo())).append("</VehicleRef>\n");
            xml.append("          <VehicleLocation><Latitude>").append(r.latitude())
                    .append("</Latitude><Longitude>").append(r.longitude()).append("</Longitude></VehicleLocation>\n");
            xml.append("          <VelocityKmh>").append(r.velocidadeKmh()).append("</VelocityKmh>\n");
            xml.append("          <DelaySeconds>").append(r.atrasoSegundos() != null ? r.atrasoSegundos() : 0).append("</DelaySeconds>\n");
            xml.append("        </MonitoredVehicleJourney>\n");
            xml.append("      </VehicleActivity>\n");
        }

        xml.append("    </VehicleMonitoringDelivery>\n");
        xml.append("  </ServiceDelivery>\n");
        xml.append("</Siri>");
        return xml.toString();
    }

    private String esc(String valor) {
        if (valor == null) {
            return "";
        }
        return valor.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}

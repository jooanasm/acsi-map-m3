package pt.uminho.map.distribuicao.conversores;

import org.springframework.stereotype.Component;
import pt.uminho.map.distribuicao.model.RegistoCanonico;

import java.time.Instant;
import java.util.List;

/**
 * Adaptador NeTEx minimo para dados estaticos (REQ-F04 / CONF-03 / RA2).
 */
@Component
public class AdaptadorNeTExMinimo implements ConversorNapAdapter {

    @Override
    public String getFormatoSaida() {
        return "NETEX";
    }

    @Override
    public String getTipoFluxoSuportado() {
        return "ESTATICO";
    }

    @Override
    public String getVersaoSchema() {
        return "1.0-min";
    }

    @Override
    public String converter(String conjuntoId, List<RegistoCanonico> registos) {
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<PublicationDelivery version=\"1.0-min\" xmlns=\"http://www.netex.org.uk/netex\">\n");
        xml.append("  <PublicationTimestamp>").append(Instant.now()).append("</PublicationTimestamp>\n");
        xml.append("  <ParticipantRef>MAP-MINHO</ParticipantRef>\n");
        xml.append("  <dataObjects>\n");
        xml.append("    <ServiceFrame id=\"").append(esc(conjuntoId)).append("\" version=\"1\">\n");
        xml.append("      <scheduledStopPoints>\n");

        for (RegistoCanonico r : registos) {
            xml.append("        <ScheduledStopPoint id=\"").append(esc(r.paragemId())).append("\">\n");
            xml.append("          <AuthorityRef>").append(esc(r.autoridadeId())).append("</AuthorityRef>\n");
            xml.append("          <LineRef>").append(esc(r.linhaId())).append("</LineRef>\n");
            xml.append("          <ServiceJourneyRef>").append(esc(r.viagemId())).append("</ServiceJourneyRef>\n");
            xml.append("          <DepartureTime>").append(esc(r.horaPartida())).append("</DepartureTime>\n");
            xml.append("          <ArrivalTime>").append(esc(r.horaChegada())).append("</ArrivalTime>\n");
            xml.append("          <Location><Latitude>").append(r.latitude())
                    .append("</Latitude><Longitude>").append(r.longitude()).append("</Longitude></Location>\n");
            xml.append("        </ScheduledStopPoint>\n");
        }

        xml.append("      </scheduledStopPoints>\n");
        xml.append("    </ServiceFrame>\n");
        xml.append("  </dataObjects>\n");
        xml.append("</PublicationDelivery>");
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

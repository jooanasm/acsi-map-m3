package pt.uminho.map.exportador.adapter;

import org.springframework.stereotype.Component;
import pt.uminho.map.exportador.model.ConjuntoExportacao;
import pt.uminho.map.exportador.model.RegistoValido;

@Component
public class AdaptadorNetex implements AdaptadorFormatoNap {

    @Override
    public String getFormatoDestino() {
        return "NeTEx";
    }

    @Override
    public String adaptar(ConjuntoExportacao conjunto) {
        StringBuilder xml = new StringBuilder();
        xml.append("""
                <?xml version="1.0" encoding="UTF-8"?>
                <PublicationDelivery xmlns="http://www.netex.org.uk/netex" version="1.0">
                  <PublicationTimestamp>%s</PublicationTimestamp>
                  <ParticipantRef>%s</ParticipantRef>
                  <Description>Conjunto %s</Description>
                  <dataObjects>
                    <TimetableFrame id="%s">
                      <vehicleJourneys>
                """.formatted(
                conjunto.timestampFecho(),
                conjunto.autoridadeId(),
                conjunto.idConjunto(),
                conjunto.idConjunto()
        ));

        for (RegistoValido r : conjunto.registos()) {
            xml.append("""
                        <ServiceJourney id="%s">
                          <LineRef ref="%s"/>
                          <passingTimes>
                            <TimetabledPassingTime>
                              <StopPointInJourneyPatternRef ref="%s"/>
                              <DepartureTime>%s</DepartureTime>
                              <ArrivalTime>%s</ArrivalTime>
                            </TimetabledPassingTime>
                          </passingTimes>
                        </ServiceJourney>
                """.formatted(
                    r.viagemId(),
                    r.linhaId(),
                    r.paragemId(),
                    r.horaPartida(),
                    r.horaChegada()
            ));
        }

        xml.append("""
                      </vehicleJourneys>
                    </TimetableFrame>
                  </dataObjects>
                </PublicationDelivery>
                """);
        return xml.toString();
    }
}
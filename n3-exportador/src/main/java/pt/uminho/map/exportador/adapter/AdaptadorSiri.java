package pt.uminho.map.exportador.adapter;

import org.springframework.stereotype.Component;
import pt.uminho.map.exportador.model.ConjuntoExportacao;
import pt.uminho.map.exportador.model.RegistoValido;

@Component
public class AdaptadorSiri implements AdaptadorFormatoNap {

    @Override
    public String getFormatoDestino() {
        return "SIRI";
    }

    @Override
    public String adaptar(ConjuntoExportacao conjunto) {
        StringBuilder xml = new StringBuilder();
        xml.append("""
                <?xml version="1.0" encoding="UTF-8"?>
                <Siri xmlns="http://www.siri.org.uk/siri" version="2.0">
                  <ServiceDelivery>
                    <ResponseTimestamp>%s</ResponseTimestamp>
                    <ProducerRef>%s</ProducerRef>
                    <VehicleMonitoringDelivery version="2.0">
                      <ResponseTimestamp>%s</ResponseTimestamp>
                """.formatted(
                conjunto.timestampFecho(),
                conjunto.autoridadeId(),
                conjunto.timestampFecho()
        ));

        for (RegistoValido r : conjunto.registos()) {
            xml.append("""
                      <VehicleActivity>
                        <RecordedAtTime>%s</RecordedAtTime>
                        <MonitoredVehicleJourney>
                          <LineRef>%s</LineRef>
                          <FramedVehicleJourneyRef>
                            <DatedVehicleJourneyRef>%s</DatedVehicleJourneyRef>
                          </FramedVehicleJourneyRef>
                          <VehicleLocation>
                            <Longitude>%s</Longitude>
                            <Latitude>%s</Latitude>
                          </VehicleLocation>
                          <MonitoredCall>
                            <StopPointRef>%s</StopPointRef>
                            <AimedDepartureTime>%s</AimedDepartureTime>
                            <AimedArrivalTime>%s</AimedArrivalTime>
                          </MonitoredCall>
                        </MonitoredVehicleJourney>
                      </VehicleActivity>
                """.formatted(
                    conjunto.timestampFecho(),
                    r.linhaId(),
                    r.viagemId(),
                    r.longitude(),
                    r.latitude(),
                    r.paragemId(),
                    r.horaPartida(),
                    r.horaChegada()
            ));
        }

        xml.append("""
                    </VehicleMonitoringDelivery>
                  </ServiceDelivery>
                </Siri>
                """);
        return xml.toString();
    }
}
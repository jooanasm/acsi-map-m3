package pt.uminho.map.exportador;

import org.junit.jupiter.api.Test;
import pt.uminho.map.exportador.adapter.RegistryAdaptadoresNap;
import pt.uminho.map.exportador.model.ConjuntoExportacao;
import pt.uminho.map.exportador.model.RegistoValido;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** T19/T20 - idConjunto deterministico e Adapters NeTEx/SIRI (Registry). */
class AdaptadoresNapInesTest {

    private final RegistryAdaptadoresNap registry = new RegistryAdaptadoresNap();

    private List<RegistoValido> registos() {
        return List.of(
                new RegistoValido("a", "l1", "AT-BRAGA", "ESTATICO", "L10", "V100", "P01", "08:00:00", "08:15:00", 41.54, -8.42),
                new RegistoValido("b", "l1", "AT-BRAGA", "ESTATICO", "L10", "V101", "P02", "09:00:00", "09:10:00", 41.55, -8.43));
    }

    @Test
    void idConjuntoEDeterministico() {
        ConjuntoExportacao c1 = ConjuntoExportacao.criar("AT-BRAGA", "NeTEx", registos());
        ConjuntoExportacao c2 = ConjuntoExportacao.criar("AT-BRAGA", "NeTEx", registos());
        assertEquals(c1.idConjunto(), c2.idConjunto());
        assertTrue(c1.idConjunto().startsWith("CONJ-"));
    }

    @Test
    void adaptadorNetexGeraXmlComServiceJourney() {
        ConjuntoExportacao c = ConjuntoExportacao.criar("AT-BRAGA", "NeTEx", registos());
        String xml = registry.obter("NeTEx").adaptar(c);
        assertTrue(xml.contains("PublicationDelivery"));
        assertTrue(xml.contains("ServiceJourney id=\"V100\""));
        assertTrue(xml.contains("ServiceJourney id=\"V101\""));
    }

    @Test
    void adaptadorSiriGeraXmlComVehicleActivity() {
        ConjuntoExportacao c = ConjuntoExportacao.criar("AT-BRAGA", "SIRI", registos());
        String xml = registry.obter("siri").adaptar(c);
        assertTrue(xml.contains("<Siri"));
        assertEquals(2, xml.split("<VehicleActivity>", -1).length - 1);
    }

    @Test
    void formatoDesconhecidoEJeitado() {
        assertThrows(UnsupportedOperationException.class, () -> registry.obter("GTFS"));
    }
}

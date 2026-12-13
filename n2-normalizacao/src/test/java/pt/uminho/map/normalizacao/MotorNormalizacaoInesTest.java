package pt.uminho.map.normalizacao;

import org.junit.jupiter.api.Test;
import pt.uminho.map.normalizacao.conversores.MotorNormalizacao;
import pt.uminho.map.normalizacao.conversores.RegistryConversores;
import pt.uminho.map.normalizacao.model.RegistoBruto;
import pt.uminho.map.normalizacao.model.RegistoCanonico;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** T12 - Motor de Normalizacao com Registry: CSV e JSON convergem para o mesmo RegistoCanonico. */
class MotorNormalizacaoInesTest {

    private final MotorNormalizacao motor = new MotorNormalizacao(new RegistryConversores());

    @Test
    void csvEJsonConvergemParaOMesmoEsquemaCanonico() throws Exception {
        RegistoBruto csv = new RegistoBruto("r1", "l1", "AT-BRAGA", "CSV", "2026-12-12T10:00:00Z",
                "autoridadeId,linhaId,viagemId,paragemId,horaPartida,horaChegada,latitude,longitude\n"
                        + "AT-BRAGA,L10,V100,P01,08:00:00,08:15:00,41.5454,-8.4265");
        RegistoBruto json = new RegistoBruto("r2", "l2", "AT-B", "JSON", "2026-12-12T10:00:00Z",
                "{\"autoridade\":\"AT-B\",\"registos\":[{\"codigoLinha\":\"L10\",\"codigoViagem\":\"V100\","
                        + "\"codigoParagem\":\"P01\",\"partida\":\"08:00:00\",\"chegada\":\"08:15:00\","
                        + "\"lat\":41.5454,\"lon\":-8.4265}]}");

        List<RegistoCanonico> c1 = motor.normalizar(csv);
        List<RegistoCanonico> c2 = motor.normalizar(json);

        assertEquals(1, c1.size());
        assertEquals(1, c2.size());
        assertEquals(c1.get(0).linhaId(), c2.get(0).linhaId());
        assertEquals(c1.get(0).viagemId(), c2.get(0).viagemId());
        assertEquals(c1.get(0).horaPartida(), c2.get(0).horaPartida());
        assertEquals(c1.get(0).latitude(), c2.get(0).latitude());
    }

    @Test
    void formatoSemConversorEJeitado() {
        RegistoBruto xml = new RegistoBruto("r3", "l3", "AT-X", "XML-LEGADO", "2026-12-12T10:00:00Z", "<a/>");
        assertThrows(UnsupportedOperationException.class, () -> motor.normalizar(xml));
    }

    @Test
    void csvComColunasEmFaltaFalha() {
        RegistoBruto csv = new RegistoBruto("r4", "l4", "AT-BRAGA", "CSV", "2026-12-12T10:00:00Z", "AT-BRAGA,L1,V1");
        assertThrows(IllegalArgumentException.class, () -> motor.normalizar(csv));
    }
}

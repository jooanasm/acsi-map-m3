package pt.uminho.map.validacao.persistencia;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import pt.uminho.map.validacao.model.RegistoCanonico;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * Repositorio de Dados Normalizados ({O.2.0.4.d} -> tabela registos_validos).
 * Dono unico de escrita: {O.2.0.3.c}. Executa upsert idempotente por id_registo
 * e impede que um evento atrasado (timestamp_evento inferior) sobrescreva um registo mais recente.
 */
@Repository
public class RepositorioRegistosValidos {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public RepositorioRegistosValidos(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public void guardarIdempotente(RegistoCanonico r) throws Exception {
        String payloadJson = objectMapper.writeValueAsString(r);
        Timestamp tsEvento = Timestamp.from(Instant.parse(r.timestampEvento()));
        Timestamp tsNorm = Timestamp.from(Instant.parse(r.timestampNormalizacao()));
        Timestamp tsVal = r.timestampValidacao() != null
                ? Timestamp.from(Instant.parse(r.timestampValidacao()))
                : Timestamp.from(Instant.now());

        jdbcTemplate.update(
                """
                INSERT INTO registos_validos (
                    id_registo, id_lote, id_fonte, autoridade_id, tipo_fluxo,
                    linha_id, viagem_id, paragem_id, hora_partida, hora_chegada,
                    id_veiculo, velocidade_kmh, atraso_segundos,
                    latitude, longitude,
                    timestamp_evento, timestamp_normalizacao, timestamp_validacao,
                    estado_validacao, payload_canonico
                ) VALUES (
                    ?, ?, ?, ?, ?,
                    ?, ?, ?, ?, ?,
                    ?, ?, ?,
                    ?, ?,
                    ?, ?, ?,
                    ?, CAST(? AS jsonb)
                )
                ON CONFLICT (id_registo) DO UPDATE SET
                    id_lote                = EXCLUDED.id_lote,
                    linha_id               = EXCLUDED.linha_id,
                    viagem_id              = EXCLUDED.viagem_id,
                    paragem_id             = EXCLUDED.paragem_id,
                    hora_partida           = EXCLUDED.hora_partida,
                    hora_chegada           = EXCLUDED.hora_chegada,
                    id_veiculo             = EXCLUDED.id_veiculo,
                    velocidade_kmh         = EXCLUDED.velocidade_kmh,
                    atraso_segundos        = EXCLUDED.atraso_segundos,
                    latitude               = EXCLUDED.latitude,
                    longitude              = EXCLUDED.longitude,
                    timestamp_evento       = EXCLUDED.timestamp_evento,
                    timestamp_normalizacao = EXCLUDED.timestamp_normalizacao,
                    timestamp_validacao    = EXCLUDED.timestamp_validacao,
                    estado_validacao       = EXCLUDED.estado_validacao,
                    payload_canonico       = EXCLUDED.payload_canonico
                WHERE EXCLUDED.timestamp_evento >= registos_validos.timestamp_evento
                """,
                r.idRegisto(), r.idLote(), r.idFonte(), r.autoridadeId(), r.tipoFluxo(),
                r.linhaId(), r.viagemId(), r.paragemId(), r.horaPartida(), r.horaChegada(),
                r.idVeiculo(), r.velocidadeKmh(), r.atrasoSegundos(),
                r.latitude(), r.longitude(),
                tsEvento, tsNorm, tsVal,
                r.estadoValidacao(), payloadJson
        );
    }
}

package pt.uminho.map.validacao.persistencia;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import pt.uminho.map.validacao.config.CacheConfiguracao;
import pt.uminho.map.validacao.model.RegistoRejeitado;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Gestor de Rejeicoes ({O.2.1.1.c}) e Repositorio de Rejeicoes ({O.2.1.2.d} -> registos_rejeitados).
 * Consome CH3 (map.rejected), garante traducao nao tecnica (REQ-US01) e grava de forma idempotente.
 */
@Service
public class GestorRejeicoes {

    private static final Logger log = LoggerFactory.getLogger(GestorRejeicoes.class);

    private final JdbcTemplate jdbcTemplate;
    private final CacheConfiguracao cacheConfiguracao;

    public GestorRejeicoes(JdbcTemplate jdbcTemplate, CacheConfiguracao cacheConfiguracao) {
        this.jdbcTemplate = jdbcTemplate;
        this.cacheConfiguracao = cacheConfiguracao;
    }

    public RegistoRejeitado enriquecer(RegistoRejeitado rejeicao) {
        String idRejeicao = (rejeicao.idRejeicao() != null && !rejeicao.idRejeicao().isBlank())
                ? rejeicao.idRejeicao()
                : UUID.randomUUID().toString();
        String autoridade = (rejeicao.autoridadeId() != null && !rejeicao.autoridadeId().isBlank())
                ? rejeicao.autoridadeId()
                : "DESCONHECIDA";
        boolean origemDesconhecida = rejeicao.origemDesconhecida()
                || "DESCONHECIDA".equalsIgnoreCase(autoridade);
        String codigo = (rejeicao.codigoRegra() != null && !rejeicao.codigoRegra().isBlank())
                ? rejeicao.codigoRegra()
                : "NORM-002";
        String motivoClaro = cacheConfiguracao.traduzirMotivoNaoTecnico(codigo, rejeicao.motivoNaoTecnico());
        String dataHora = (rejeicao.dataHoraRejeicao() != null && !rejeicao.dataHoraRejeicao().isBlank())
                ? rejeicao.dataHoraRejeicao()
                : Instant.now().toString();

        return new RegistoRejeitado(
                idRejeicao,
                rejeicao.idRegisto(),
                rejeicao.idLote() != null ? rejeicao.idLote() : "LOTE-DESCONHECIDO",
                rejeicao.idFonte() != null ? rejeicao.idFonte() : "DESCONHECIDA",
                autoridade,
                rejeicao.faseFalha() != null ? rejeicao.faseFalha() : "NORMALIZACAO",
                codigo,
                rejeicao.campoAfetado(),
                rejeicao.motivoTecnico() != null ? rejeicao.motivoTecnico() : motivoClaro,
                motivoClaro,
                origemDesconhecida,
                rejeicao.payloadOriginal(),
                dataHora
        );
    }

    public void processarEGuardar(RegistoRejeitado entrada) {
        processarEGuardar(entrada, null, null);
    }

    public void processarEGuardar(RegistoRejeitado entrada, String formatoOrigem, String conversorUsado) {
        RegistoRejeitado r = enriquecer(entrada);
        Timestamp ts = Timestamp.from(Instant.parse(r.dataHoraRejeicao()));
        String formatoEfetivo = (formatoOrigem != null && !formatoOrigem.isBlank())
                ? formatoOrigem
                : cacheConfiguracao.obterConversorPorFonte(r.idFonte()).orElse(null);

        jdbcTemplate.update(
                """
                INSERT INTO registos_rejeitados (
                    id_rejeicao, id_registo, id_lote, id_fonte, autoridade_id,
                    fase_falha, codigo_regra, campo_afetado,
                    motivo_tecnico, motivo_nao_tecnico,
                    origem_desconhecida, payload_original,
                    formato_origem, conversor_usado, data_hora_rejeicao
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id_rejeicao) DO NOTHING
                """,
                r.idRejeicao(), r.idRegisto(), r.idLote(), r.idFonte(), r.autoridadeId(),
                r.faseFalha(), r.codigoRegra(), r.campoAfetado(),
                r.motivoTecnico(), r.motivoNaoTecnico(),
                r.origemDesconhecida(), r.payloadOriginal(),
                formatoEfetivo, conversorUsado, ts
        );
        log.info("[N2-REJEICOES] {O.2.1.1.c} Rejeicao {} guardada ({} / {} / autoridade={} / formato={})",
                r.idRejeicao(), r.faseFalha(), r.codigoRegra(), r.autoridadeId(), formatoEfetivo);
    }
}

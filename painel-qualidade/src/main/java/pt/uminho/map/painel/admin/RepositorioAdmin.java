package pt.uminho.map.painel.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Repositorio de Administracao e Configuracao (P5):
 *  - {O.5.0.1.d} fontes_dados e regras_validacao
 *  - {O.5.0.3.d} auditoria_config
 *  - {O.5.1.2.d} config_simulador
 */
@Repository
public class RepositorioAdmin {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public RepositorioAdmin(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public List<Map<String, Object>> listarFontes() {
        return jdbcTemplate.queryForList(
                """
                SELECT id_fonte, autoridade_id, nome_fonte, tipo_fluxo, is_sintetica,
                       formato_origem, conversor_codigo, endpoint_origem, ativa, atualizado_em
                FROM fontes_dados
                ORDER BY id_fonte ASC
                """
        );
    }

    public Optional<Map<String, Object>> procurarFonte(String idFonte) {
        var lista = jdbcTemplate.queryForList(
                """
                SELECT id_fonte, autoridade_id, nome_fonte, tipo_fluxo, is_sintetica,
                       formato_origem, conversor_codigo, endpoint_origem, ativa
                FROM fontes_dados
                WHERE UPPER(id_fonte) = UPPER(?)
                """,
                idFonte
        );
        return lista.isEmpty() ? Optional.empty() : Optional.of(lista.get(0));
    }

    public void guardarFonte(
            String idFonte,
            String autoridadeId,
            String nomeFonte,
            String territorio,
            String tipoFluxo,
            boolean isSintetica,
            String formatoOrigem,
            String conversorCodigo,
            String endpointOrigem,
            boolean ativa) {

        jdbcTemplate.update(
                """
                INSERT INTO autoridades_transporte (autoridade_id, nome, territorio_concessao, ativa)
                VALUES (?, ?, ?, TRUE)
                ON CONFLICT (autoridade_id) DO NOTHING
                """,
                autoridadeId, nomeFonte, territorio != null ? territorio : autoridadeId
        );

        jdbcTemplate.update(
                """
                INSERT INTO fontes_dados (
                    id_fonte, autoridade_id, nome_fonte, tipo_fluxo, is_sintetica,
                    formato_origem, conversor_codigo, endpoint_origem, ativa, atualizado_em
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (id_fonte) DO UPDATE SET
                    autoridade_id    = EXCLUDED.autoridade_id,
                    nome_fonte       = EXCLUDED.nome_fonte,
                    tipo_fluxo       = EXCLUDED.tipo_fluxo,
                    is_sintetica     = EXCLUDED.is_sintetica,
                    formato_origem   = EXCLUDED.formato_origem,
                    conversor_codigo = EXCLUDED.conversor_codigo,
                    endpoint_origem  = EXCLUDED.endpoint_origem,
                    ativa            = EXCLUDED.ativa,
                    atualizado_em    = NOW()
                """,
                idFonte, autoridadeId, nomeFonte, tipoFluxo, isSintetica,
                formatoOrigem, conversorCodigo, endpointOrigem, ativa
        );
    }

    public List<Map<String, Object>> listarRegras() {
        return jdbcTemplate.queryForList(
                """
                SELECT codigo_regra, tipo_regra, tipo_fluxo_alvo, campo_alvo,
                       expressao_condicao, parametros_json::text AS parametros_json,
                       mensagem_nao_tecnica, ativa, atualizado_em
                FROM regras_validacao
                ORDER BY codigo_regra ASC
                """
        );
    }

    public Optional<Map<String, Object>> procurarRegra(String codigoRegra) {
        var lista = jdbcTemplate.queryForList(
                """
                SELECT codigo_regra, tipo_regra, tipo_fluxo_alvo, campo_alvo,
                       expressao_condicao, parametros_json::text AS parametros_json,
                       mensagem_nao_tecnica, ativa
                FROM regras_validacao
                WHERE UPPER(codigo_regra) = UPPER(?)
                """,
                codigoRegra
        );
        return lista.isEmpty() ? Optional.empty() : Optional.of(lista.get(0));
    }

    public int atualizarRegra(String codigoRegra, Boolean ativa, String parametrosJson, String mensagemNaoTecnica) {
        return jdbcTemplate.update(
                """
                UPDATE regras_validacao
                SET ativa                = COALESCE(?, ativa),
                    parametros_json      = COALESCE(CAST(? AS jsonb), parametros_json),
                    mensagem_nao_tecnica = COALESCE(?, mensagem_nao_tecnica),
                    atualizado_em        = NOW()
                WHERE UPPER(codigo_regra) = UPPER(?)
                """,
                ativa, parametrosJson, mensagemNaoTecnica, codigoRegra
        );
    }

    public Map<String, Object> obterConfigSimulador() {
        var lista = jdbcTemplate.queryForList(
                """
                SELECT id_parametrizacao, num_veiculos, num_rotas, frequencia_eventos_seg,
                       cenario_ativo, em_execucao, atualizado_em
                FROM config_simulador
                WHERE id_parametrizacao = 'DEFAULT'
                """
        );
        if (!lista.isEmpty()) {
            return lista.get(0);
        }
        Map<String, Object> def = new LinkedHashMap<>();
        def.put("id_parametrizacao", "DEFAULT");
        def.put("num_veiculos", 20);
        def.put("num_rotas", 5);
        def.put("frequencia_eventos_seg", 10);
        def.put("cenario_ativo", "normal");
        def.put("em_execucao", false);
        return def;
    }

    public void guardarConfigSimulador(int numVeiculos, int numRotas, int frequenciaEventosSeg, String cenarioAtivo) {
        jdbcTemplate.update(
                """
                INSERT INTO config_simulador (
                    id_parametrizacao, num_veiculos, num_rotas, frequencia_eventos_seg, cenario_ativo, atualizado_em
                ) VALUES ('DEFAULT', ?, ?, ?, ?, NOW())
                ON CONFLICT (id_parametrizacao) DO UPDATE SET
                    num_veiculos           = EXCLUDED.num_veiculos,
                    num_rotas              = EXCLUDED.num_rotas,
                    frequencia_eventos_seg = EXCLUDED.frequencia_eventos_seg,
                    cenario_ativo          = EXCLUDED.cenario_ativo,
                    atualizado_em          = NOW()
                """,
                numVeiculos, numRotas, frequenciaEventosSeg, cenarioAtivo
        );
    }

    public void atualizarEstadoExecucaoSimulador(boolean emExecucao) {
        jdbcTemplate.update(
                "UPDATE config_simulador SET em_execucao = ?, atualizado_em = NOW() WHERE id_parametrizacao = 'DEFAULT'",
                emExecucao
        );
    }

    public void registarAuditoria(
            String entidadeTipo,
            String entidadeId,
            String operacao,
            String administrador,
            Object valorAnterior,
            Object valorNovo) {
        try {
            String antJson = valorAnterior != null ? objectMapper.writeValueAsString(valorAnterior) : null;
            String novoJson = objectMapper.writeValueAsString(valorNovo);
            jdbcTemplate.update(
                    """
                    INSERT INTO auditoria_config (
                        entidade_tipo, entidade_id, operacao, administrador, valor_anterior, valor_novo
                    ) VALUES (?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb))
                    """,
                    entidadeTipo, entidadeId, operacao, administrador, antJson, novoJson
            );
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao registar auditoria de configuracao: " + e.getMessage(), e);
        }
    }

    public List<Map<String, Object>> listarAuditoria(int limite) {
        int lim = Math.max(1, Math.min(limite, 200));
        return jdbcTemplate.queryForList(
                """
                SELECT id_auditoria, entidade_tipo, entidade_id, operacao, administrador,
                       valor_anterior::text AS valor_anterior, valor_novo::text AS valor_novo, data_hora
                FROM auditoria_config
                ORDER BY data_hora DESC
                LIMIT ?
                """,
                lim
        );
    }
}

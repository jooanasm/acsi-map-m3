package pt.uminho.map.ingestao;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.component.kafka.KafkaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface de Ingestao Multientidade ({O.1.0.1.i}) e Controlador de Rececao ({O.1.0.1.c}).
 * Implementa UC.1.0.1, UC.1.0.2, UC.1.0.3, padrao Splitter e DC12/RNF01.
 */
@RestController
@RequestMapping("/api")
public class IngestaoController {

    private static final Logger log = LoggerFactory.getLogger(IngestaoController.class);

    private final ProducerTemplate producerTemplate;
    private final ObjectMapper objectMapper;
    private final RepositorioIngestao repositorio;

    public IngestaoController(
            ProducerTemplate producerTemplate,
            ObjectMapper objectMapper,
            RepositorioIngestao repositorio) {
        this.producerTemplate = producerTemplate;
        this.objectMapper = objectMapper;
        this.repositorio = repositorio;
    }

    @GetMapping("/ingest/fontes")
    public ResponseEntity<?> listarFontesAtivas() {
        return ResponseEntity.ok(repositorio.listarFontesEmCache());
    }

    @PostMapping("/ingest")
    public ResponseEntity<?> receberLote(
            @RequestHeader(value = "X-Fonte-Id", required = false) String idFonteHeader,
            @RequestHeader(value = "X-Formato", required = false) String formatoHeader,
            @RequestHeader(value = "X-Lote-Id", required = false) String idLoteHeader,
            @RequestBody(required = false) String payload) {

        String timestamp = Instant.now().toString();
        String idLoteInicial = (idLoteHeader != null && !idLoteHeader.isBlank())
                ? idLoteHeader.trim()
                : UUID.randomUUID().toString();

        // 1. UC.1.0.2 - Identificar fonte e confirmar estado ativo em fontes_dados ({O.5.0.1.d})
        Optional<FonteConfig> fonteOpt = repositorio.procurarFonteAtiva(idFonteHeader);
        if (fonteOpt.isEmpty()) {
            String fonteRecebida = (idFonteHeader != null && !idFonteHeader.isBlank())
                    ? idFonteHeader.trim().toUpperCase(Locale.ROOT)
                    : "DESCONHECIDA";
            String formatoRecusado = (formatoHeader != null && !formatoHeader.isBlank())
                    ? formatoHeader.trim().toUpperCase(Locale.ROOT)
                    : "DESCONHECIDO";

            repositorio.registarLoteIdempotente(
                    idLoteInicial, fonteRecebida, "DESCONHECIDA", formatoRecusado,
                    0, "RECUSADO", "Fonte desconhecida ou inativa"
            );
            publicarRejeicaoLote(
                    idLoteInicial, fonteRecebida, "DESCONHECIDA",
                    "REC-001", "X-Fonte-Id",
                    "Fonte nao encontrada ou inativa em fontes_dados: " + fonteRecebida,
                    "A entidade emissora nao esta registada ou encontra-se inativa no sistema.",
                    true, truncarPayload(payload), timestamp
            );
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "status", "RECUSADO",
                    "codigoRegra", "REC-001",
                    "idLote", idLoteInicial,
                    "motivo", "Fonte desconhecida ou inativa"
            ));
        }

        FonteConfig fonte = fonteOpt.get();
        String formato = (formatoHeader != null && !formatoHeader.isBlank())
                ? formatoHeader.trim().toUpperCase(Locale.ROOT)
                : fonte.formatoOrigem().toUpperCase(Locale.ROOT);

        // 2. UC.1.0.1 - Validar integridade basica (nao vazio)
        if (payload == null || payload.isBlank()) {
            repositorio.registarLoteIdempotente(
                    idLoteInicial, fonte.idFonte(), fonte.autoridadeId(), formato,
                    0, "RECUSADO", "Lote vazio ou corrompido"
            );
            publicarRejeicaoLote(
                    idLoteInicial, fonte.idFonte(), fonte.autoridadeId(),
                    "REC-002", "payload",
                    "Corpo HTTP vazio na submissao INT-01",
                    "O ficheiro ou lote submetido encontra-se vazio ou num formato ilegivel.",
                    false, null, timestamp
            );
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "status", "RECUSADO",
                    "codigoRegra", "REC-002",
                    "idLote", idLoteInicial,
                    "motivo", "Lote vazio ou corrompido"
            ));
        }

        // 3. Padrao Splitter: dividir lote (CSV por linha, JSON por array ou wrapper registos[])
        ResultadoSplit split;
        try {
            split = dividirLote(payload, formato, idLoteHeader);
        } catch (Exception e) {
            repositorio.registarLoteIdempotente(
                    idLoteInicial, fonte.idFonte(), fonte.autoridadeId(), formato,
                    0, "RECUSADO", "Formato invalido: " + e.getMessage()
            );
            publicarRejeicaoLote(
                    idLoteInicial, fonte.idFonte(), fonte.autoridadeId(),
                    "REC-002", "payload",
                    "Erro ao dividir lote (" + formato + "): " + e.getMessage(),
                    "O ficheiro ou lote submetido encontra-se vazio ou num formato ilegivel.",
                    false, truncarPayload(payload), timestamp
            );
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                    "status", "RECUSADO",
                    "codigoRegra", "REC-002",
                    "idLote", idLoteInicial,
                    "motivo", "Formato invalido"
            ));
        }

        String idLote = split.idLote();

        // 4. Idempotencia de lote em lotes_rececao ({O.1.0.3.d})
        if (repositorio.loteJaAceite(idLote)) {
            return ResponseEntity.status(HttpStatus.OK).body(Map.of(
                    "status", "DUPLICADO",
                    "idLote", idLote,
                    "idFonte", fonte.idFonte(),
                    "autoridadeId", fonte.autoridadeId(),
                    "mensagem", "Lote ja recebido anteriormente; reprocessamento ignorado"
            ));
        }

        // 5. Publicar cada registo individual em CH1 (map.ingest.raw) segundo Contrato v1.0
        List<String> mensagensJson = new ArrayList<>(split.registos().size());
        try {
            for (String registoBruto : split.registos()) {
                String idRegisto = gerarIdDeterministico(fonte.autoridadeId(), formato, registoBruto);
                Map<String, Object> envelope = new LinkedHashMap<>();
                envelope.put("idRegisto", idRegisto);
                envelope.put("idLote", idLote);
                envelope.put("idFonte", fonte.idFonte());
                envelope.put("autoridadeId", fonte.autoridadeId());
                envelope.put("formato", formato);
                envelope.put("tipoFluxo", fonte.tipoFluxo());
                envelope.put("cenarioSimulacao", null);
                envelope.put("timestampRececao", timestamp);
                envelope.put("payloadBruto", registoBruto);
                mensagensJson.add(objectMapper.writeValueAsString(envelope));
            }
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "status", "ERRO",
                    "idLote", idLote,
                    "motivo", "Falha ao serializar mensagens do lote"
            ));
        }

        try {
            for (String json : mensagensJson) {
                producerTemplate.sendBodyAndHeader(
                        "direct:publicar-raw",
                        json,
                        KafkaConstants.KEY,
                        fonte.autoridadeId()
                );
            }
        } catch (Exception e) {
            // RNF01 (M2 Tabela 10): se o canal Kafka nao aceitar, devolver 503 em <= 1-2s
            log.error("[N1-INGESTAO] Falha ao publicar lote {} no Kafka: {}", idLote, e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                    "status", "INDISPONIVEL",
                    "idLote", idLote,
                    "motivo", "Canal de mensageria indisponivel, tente mais tarde"
            ));
        }

        // 6. UC.1.0.3 - Registar rececao bruta em lotes_rececao ({O.1.0.3.d})
        repositorio.registarLoteIdempotente(
                idLote, fonte.idFonte(), fonte.autoridadeId(), formato,
                mensagensJson.size(), "ACEITE", null
        );

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "status", "ACEITE",
                "idLote", idLote,
                "idFonte", fonte.idFonte(),
                "autoridadeId", fonte.autoridadeId(),
                "formato", formato,
                "totalRegistos", mensagensJson.size()
        ));
    }

    ResultadoSplit dividirLote(String payload, String formato, String idLoteHeader) throws Exception {
        List<String> lista = new ArrayList<>();
        String idLoteResolvido = (idLoteHeader != null && !idLoteHeader.isBlank())
                ? idLoteHeader.trim()
                : null;

        if ("CSV".equals(formato)) {
            String[] linhas = payload.split("\\r?\\n");
            for (int i = 0; i < linhas.length; i++) {
                String linha = linhas[i].trim();
                if (linha.isEmpty()) {
                    continue;
                }
                if (i == 0 && (linha.toLowerCase(Locale.ROOT).contains("autoridadeid")
                        || linha.toLowerCase(Locale.ROOT).contains("linhaid"))) {
                    continue;
                }
                lista.add(linha);
            }
        } else if ("JSON".equals(formato)) {
            JsonNode root = objectMapper.readTree(payload);
            if (root == null || root.isNull()) {
                throw new IllegalArgumentException("JSON vazio");
            }
            if (root.isObject() && root.has("registos") && root.get("registos").isArray()) {
                if (idLoteResolvido == null && root.hasNonNull("loteId") && !root.get("loteId").asText().isBlank()) {
                    idLoteResolvido = root.get("loteId").asText().trim();
                }
                for (JsonNode item : root.get("registos")) {
                    lista.add(objectMapper.writeValueAsString(item));
                }
            } else if (root.isArray()) {
                for (JsonNode item : root) {
                    lista.add(objectMapper.writeValueAsString(item));
                }
            } else if (root.isObject()) {
                if (idLoteResolvido == null && root.hasNonNull("loteId") && !root.get("loteId").asText().isBlank()) {
                    idLoteResolvido = root.get("loteId").asText().trim();
                }
                lista.add(objectMapper.writeValueAsString(root));
            } else {
                throw new IllegalArgumentException("Estrutura JSON nao suportada");
            }
        } else {
            throw new IllegalArgumentException("Formato nao suportado na ingestao INT-01: " + formato);
        }

        if (lista.isEmpty()) {
            throw new IllegalArgumentException("Nenhum registo encontrado no lote");
        }
        if (idLoteResolvido == null) {
            idLoteResolvido = UUID.randomUUID().toString();
        }
        return new ResultadoSplit(idLoteResolvido, lista);
    }

    static String gerarIdDeterministico(String autoridadeId, String formato, String payloadBruto) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String base = autoridadeId + "|" + formato + "|" + payloadBruto.trim();
            byte[] hash = md.digest(base.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponivel", e);
        }
    }

    private void publicarRejeicaoLote(
            String idLote,
            String idFonte,
            String autoridadeId,
            String codigoRegra,
            String campoAfetado,
            String motivoTecnico,
            String motivoNaoTecnico,
            boolean origemDesconhecida,
            String payloadOriginal,
            String timestamp) {
        try {
            Map<String, Object> rejeicao = new LinkedHashMap<>();
            rejeicao.put("idRejeicao", UUID.randomUUID().toString());
            rejeicao.put("idRegisto", null);
            rejeicao.put("idLote", idLote);
            rejeicao.put("idFonte", idFonte);
            rejeicao.put("autoridadeId", autoridadeId);
            rejeicao.put("faseFalha", "INGESTAO");
            rejeicao.put("codigoRegra", codigoRegra);
            rejeicao.put("campoAfetado", campoAfetado);
            rejeicao.put("motivoTecnico", motivoTecnico);
            rejeicao.put("motivoNaoTecnico", motivoNaoTecnico);
            rejeicao.put("origemDesconhecida", origemDesconhecida);
            rejeicao.put("payloadOriginal", payloadOriginal);
            rejeicao.put("dataHoraRejeicao", timestamp);

            String json = objectMapper.writeValueAsString(rejeicao);
            producerTemplate.sendBodyAndHeader("direct:publicar-rejeitado", json, KafkaConstants.KEY, autoridadeId);
        } catch (Exception e) {
            log.warn("[N1-INGESTAO] Nao foi possivel publicar rejeicao do lote {} em map.rejected: {}", idLote, e.getMessage());
        }
    }

    private String truncarPayload(String payload) {
        if (payload == null) {
            return null;
        }
        return payload.length() > 500 ? payload.substring(0, 500) + "..." : payload;
    }

    record ResultadoSplit(String idLote, List<String> registos) {}
}

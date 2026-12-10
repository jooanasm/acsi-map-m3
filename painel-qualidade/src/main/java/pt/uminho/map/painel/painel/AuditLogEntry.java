package pt.uminho.map.painel.painel;

public record AuditLogEntry(
        long id,
        String timestampUtc,
        String utilizador,
        String acao,
        String entidade,
        String detalhe
) {}

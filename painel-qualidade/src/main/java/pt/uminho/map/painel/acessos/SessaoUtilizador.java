package pt.uminho.map.painel.acessos;

import java.time.Instant;

public record SessaoUtilizador(
        String token,
        String nome,
        String perfil,
        String autoridadeId,
        Instant expiraEm
) {}
package pt.uminho.map.painel.acessos;

public record Utilizador(
        String idUtilizador,
        String nome,
        String email,
        String password,
        String perfil,
        String autoridadeId
) {}
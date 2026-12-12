package pt.uminho.map.validacao.conversores;

import pt.uminho.map.validacao.model.RegistoCanonico;

/**
 * Resultado rastreavel do Filtro 1 ({O.2.0.1.c} Motor de Normalizacao):
 * preserva o registo canonico produzido, o formato de origem efetivo,
 * o conversor concreto selecionado no Registry e a duracao medida em ms.
 */
public record ResultadoNormalizacao(
        RegistoCanonico registoCanonico,
        String formatoOrigem,
        String conversorUsado,
        double duracaoMs
) {}

package com.jonatas.shortlinkfactory.dto;

import java.time.Instant;
import java.util.List;

/**
 * Estatísticas de um link. {@code cliquesPorDia} usa datas no fuso America/Sao_Paulo,
 * em ordem crescente, e só lista dias que tiveram cliques.
 */
public record EstatisticasResponse(
        String codigo,
        String urlOriginal,
        Instant criadoEm,
        Instant expiraEm,
        Integer limiteCliques,
        long totalCliques,
        List<CliquesPorDia> cliquesPorDia) {
}

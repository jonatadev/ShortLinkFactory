package com.jonatas.shortlinkfactory.dto;

import java.time.Instant;

public record LinkResponse(
        String codigo,
        String urlCurta,
        String urlOriginal,
        Instant criadoEm,
        Instant expiraEm,
        Integer limiteCliques) {
}

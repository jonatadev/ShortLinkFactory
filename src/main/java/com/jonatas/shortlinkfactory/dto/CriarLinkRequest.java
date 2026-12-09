package com.jonatas.shortlinkfactory.dto;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;

/**
 * Pedido de criação de link.
 *
 * @param url           URL original (obrigatória, http:// ou https://)
 * @param alias         alias personalizado (opcional; se ausente o código é gerado)
 * @param expiraEm      instante de expiração (opcional, precisa estar no futuro)
 * @param limiteCliques número máximo de redirecionamentos (opcional, mínimo 1)
 */
public record CriarLinkRequest(@NotBlank(message = "url é obrigatória") String url,String alias, Instant expiraEm, Integer limiteCliques) {
}

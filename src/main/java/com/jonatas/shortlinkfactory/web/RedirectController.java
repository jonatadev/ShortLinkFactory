package com.jonatas.shortlinkfactory.web;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.jonatas.shortlinkfactory.service.ShortLinkService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "Redirecionamento", description = "Acesso ao link curto")
public class RedirectController {

    private static final String PROBLEM = "application/problem+json";

    private final ShortLinkService service;

    public RedirectController(ShortLinkService service) {
        this.service = service;
    }

    /**
     * Redireciona com 302 Found. O padrão do caminho aceita apenas os caracteres
     * válidos em códigos e aliases, para não capturar coisas como /favicon.ico.
     */
    @Operation(summary = "Redireciona para a URL original",
            description = "Cada acesso bem-sucedido incrementa o contador e registra o clique (regras 4 a 6).")
    @ApiResponse(responseCode = "302", description = "Redireciona para a URL original",
            headers = @Header(name = "Location", description = "URL original, codificada para o cabeçalho"))
    @ApiResponse(responseCode = "404", description = "Código inexistente",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "410", description = "Link expirado ou com o limite de cliques atingido",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{codigo:[A-Za-z0-9-]+}")
    public ResponseEntity<Void> redirecionar(
            @Parameter(description = "Código gerado ou alias", example = "promo") @PathVariable String codigo) {
        String destino = service.resolverParaRedirecionamento(codigo);
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(destino)).build();
    }
}

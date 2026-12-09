package com.jonatas.shortlinkfactory.web;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jonatas.shortlinkfactory.domain.ShortLink;
import com.jonatas.shortlinkfactory.dto.CriarLinkRequest;
import com.jonatas.shortlinkfactory.dto.EstatisticasResponse;
import com.jonatas.shortlinkfactory.dto.LinkResponse;
import com.jonatas.shortlinkfactory.service.ShortLinkService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/links")
@Tag(name = "Links", description = "Criação de links curtos e estatísticas de cliques")
public class LinkController {

    private static final String PROBLEM = "application/problem+json";

    private final ShortLinkService service;
    private final String baseUrl;

    public LinkController(ShortLinkService service, @Value("${app.base-url}") String baseUrl) {
        this.service = service;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    @Operation(summary = "Cria um link curto",
            description = "Gera um código de 6 caracteres base62 ou usa o `alias` informado (regras 1 a 3).")
    @ApiResponse(responseCode = "201", description = "Link criado; o cabeçalho `Location` traz a URL curta")
    @ApiResponse(responseCode = "400", description = "URL, alias, `expiraEm` ou `limiteCliques` inválidos",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Alias já existe",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<LinkResponse> criar(@Valid @RequestBody CriarLinkRequest pedido) {
        ShortLink link = service.criar(pedido);
        String urlCurta = baseUrl + "/" + link.getCodigo();
        LinkResponse resposta = new LinkResponse(
                link.getCodigo(),
                urlCurta,
                link.getUrlOriginal(),
                link.getCriadoEm(),
                link.getExpiraEm(),
                link.getLimiteCliques());
        return ResponseEntity.created(URI.create(urlCurta)).body(resposta);
    }

    @Operation(summary = "Estatísticas de um link",
            description = "Total de cliques e cliques por dia no fuso `America/Sao_Paulo` (regra 7).")
    @ApiResponse(responseCode = "200", description = "Estatísticas do link")
    @ApiResponse(responseCode = "404", description = "Código inexistente",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{codigo}/stats")
    public EstatisticasResponse estatisticas(
            @Parameter(description = "Código gerado ou alias", example = "promo") @PathVariable String codigo) {
        return service.estatisticas(codigo);
    }
}

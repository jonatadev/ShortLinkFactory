package com.jonatas.shortlinkfactory.web;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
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

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/links")
public class LinkController {

    private final ShortLinkService service;
    private final String baseUrl;

    public LinkController(ShortLinkService service, @Value("${app.base-url}") String baseUrl) {
        this.service = service;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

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

    @GetMapping("/{codigo}/stats")
    public EstatisticasResponse estatisticas(@PathVariable String codigo) {
        return service.estatisticas(codigo);
    }
}

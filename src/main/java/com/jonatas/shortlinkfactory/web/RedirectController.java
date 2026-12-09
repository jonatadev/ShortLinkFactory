package com.jonatas.shortlinkfactory.web;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.jonatas.shortlinkfactory.service.ShortLinkService;

@RestController
public class RedirectController {

    private final ShortLinkService service;

    public RedirectController(ShortLinkService service) {
        this.service = service;
    }

    /**
     * Redireciona com 302 Found. O padrão do caminho aceita apenas os caracteres
     * válidos em códigos e aliases, para não capturar coisas como /favicon.ico.
     */
    @GetMapping("/{codigo:[A-Za-z0-9-]+}")
    public ResponseEntity<Void> redirecionar(@PathVariable String codigo) {
        String destino = service.resolverParaRedirecionamento(codigo);
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(destino)).build();
    }
}

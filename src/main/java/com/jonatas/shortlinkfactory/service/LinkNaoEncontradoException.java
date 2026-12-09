package com.jonatas.shortlinkfactory.service;

/** Código inexistente (404 Not Found). */
public class LinkNaoEncontradoException extends RuntimeException {

    public LinkNaoEncontradoException(String codigo) {
        super("Link \"" + codigo + "\" não encontrado.");
    }
}

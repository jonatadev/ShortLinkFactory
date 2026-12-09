package com.jonatas.shortlinkfactory.service;

/** Base das situações em que o link existe, mas não pode mais redirecionar (410 Gone). */
public abstract class LinkIndisponivelException extends RuntimeException {

    protected LinkIndisponivelException(String mensagem) {
        super(mensagem);
    }
}

package com.jonatas.shortlinkfactory.service;

/** Base das violações de regra que resultam em 400 Bad Request. */
public abstract class RequisicaoInvalidaException extends RuntimeException {

    protected RequisicaoInvalidaException(String mensagem) {
        super(mensagem);
    }
}

package com.jonatas.shortlinkfactory.service;

/** Regra 2: alias precisa ter de 3 a 20 caracteres (letras, números e hífen) e não pode ser reservado. */
public class AliasInvalidoException extends RequisicaoInvalidaException {

    public AliasInvalidoException(String mensagem) {
        super(mensagem);
    }
}

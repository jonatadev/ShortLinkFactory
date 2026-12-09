package com.jonatas.shortlinkfactory.service;

/** Parâmetro opcional com valor inválido (ex.: limite de cliques menor que 1, expiração no passado). */
public class ParametroInvalidoException extends RequisicaoInvalidaException {

    public ParametroInvalidoException(String mensagem) {
        super(mensagem);
    }
}

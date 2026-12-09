package com.jonatas.shortlinkfactory.service;

/** Regra 5: link que atingiu o limite de cliques (410 Gone). */
public class LimiteDeCliquesAtingidoException extends LinkIndisponivelException {

    public LimiteDeCliquesAtingidoException(String codigo) {
        super("O link \"" + codigo + "\" atingiu o limite de cliques.");
    }
}

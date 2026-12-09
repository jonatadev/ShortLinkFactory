package com.jonatas.shortlinkfactory.service;

/** Regra 4: link expirado (410 Gone). */
public class LinkExpiradoException extends LinkIndisponivelException {

    public LinkExpiradoException(String codigo) {
        super("O link \"" + codigo + "\" expirou.");
    }
}

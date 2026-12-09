package com.jonatas.shortlinkfactory.service;

/** Regra 3: alias já usado por outro link (409 Conflict). */
public class AliasDuplicadoException extends RuntimeException {

    public AliasDuplicadoException(String alias) {
        super("O alias \"" + alias + "\" já está em uso.");
    }
}

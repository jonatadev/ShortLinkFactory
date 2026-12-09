package com.jonatas.shortlinkfactory.service;

/** Regra 1: a URL original precisa ser válida e usar http:// ou https://. */
public class UrlInvalidaException extends RequisicaoInvalidaException {

    public UrlInvalidaException(String url) {
        super("URL inválida: \"" + url + "\". Informe uma URL absoluta começando com http:// ou https://.");
    }
}

package com.jonatas.shortlinkfactory.service;

import java.security.SecureRandom;
import java.util.random.RandomGenerator;

import org.springframework.stereotype.Component;

/** Regra 2: código gerado automaticamente com 6 caracteres base62 (0-9, A-Z, a-z). */
@Component
public class GeradorDeCodigoBase62 implements GeradorDeCodigo {

    static final String ALFABETO = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    static final int TAMANHO = 6;

    private final RandomGenerator random;

    public GeradorDeCodigoBase62() {
        this(new SecureRandom());
    }

    GeradorDeCodigoBase62(RandomGenerator random) {
        this.random = random;
    }

    @Override
    public String gerar() {
        StringBuilder codigo = new StringBuilder(TAMANHO);
        for (int i = 0; i < TAMANHO; i++) {
            codigo.append(ALFABETO.charAt(random.nextInt(ALFABETO.length())));
        }
        return codigo.toString();
    }
}

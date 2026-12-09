package com.jonatas.shortlinkfactory.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class GeradorDeCodigoBase62Test {

    private final GeradorDeCodigoBase62 gerador = new GeradorDeCodigoBase62();

    @RepeatedTest(50)
    void geraSeisCaracteresBase62() {
        assertThat(gerador.gerar()).matches("^[0-9A-Za-z]{6}$");
    }

    @Test
    void codigosSucessivosSaoDiferentes() {
        Set<String> codigos = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            codigos.add(gerador.gerar());
        }
        assertThat(codigos).hasSizeGreaterThan(995);
    }

    @Test
    void usaTodoOAlfabeto() {
        GeradorDeCodigoBase62 deterministico = new GeradorDeCodigoBase62(new Random(42));
        Set<Character> vistos = new HashSet<>();
        for (int i = 0; i < 2000; i++) {
            deterministico.gerar().chars().forEach(c -> vistos.add((char) c));
        }
        assertThat(vistos).hasSize(GeradorDeCodigoBase62.ALFABETO.length());
    }
}

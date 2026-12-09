package com.jonatas.shortlinkfactory.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Relógio da aplicação. Toda regra que depende de "agora" usa este bean,
 * para que os testes possam fixar ou avançar o tempo.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}

package com.jonatas.shortlinkfactory.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;

/** Metadados da especificação OpenAPI servida em /api/openapi e publicada no site de documentação. */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI shortLinkFactoryOpenApi() {
        return new OpenAPI()
                .servers(List.of(new Server().url("http://localhost:8080").description("Local (docker compose)")))
                .info(new Info()
                        .title("ShortLinkFactory")
                        .version("v1")
                        .description("""
                                Encurtador de URLs. Os erros seguem o RFC 9457 (`application/problem+json`), \
                                com `type` no formato `urn:shortlinkfactory:erro:<tipo>`.""")
                        .license(new License().name("Código no GitHub")
                                .url("https://github.com/jonatadev/ShortLinkFactory")));
    }
}

package com.jonatas.shortlinkfactory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Confere a especificação OpenAPI servida em /api/openapi e a grava em target/openapi.json,
 * de onde o workflow de documentação a publica no site (página "API").
 */
@SpringBootTest
@AutoConfigureMockMvc
class DocumentacaoOpenApiTest {

    static final Path ARQUIVO_GERADO = Path.of("target", "openapi.json");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;

    @Test
    void especificacaoDocumentaOsEndpointsEOsErrosEEhGravadaParaOSite() throws Exception {
        String corpo = mvc.perform(get("/api/openapi"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode spec = json.readTree(corpo);
        assertThat(spec.path("openapi").asText()).startsWith("3.");
        assertThat(spec.path("info").path("title").asText()).isEqualTo("ShortLinkFactory");

        JsonNode paths = spec.path("paths");
        assertThat(paths.path("/api/links").path("post").path("responses").has("201")).isTrue();
        assertThat(paths.path("/api/links").path("post").path("responses").has("409")).isTrue();
        assertThat(paths.path("/api/links/{codigo}/stats").path("get").path("responses").has("404")).isTrue();
        assertThat(paths.path("/{codigo}").path("get").path("responses").has("302")).isTrue();
        assertThat(paths.path("/{codigo}").path("get").path("responses").has("410")).isTrue();

        Files.createDirectories(ARQUIVO_GERADO.getParent());
        Files.writeString(ARQUIVO_GERADO, json.writerWithDefaultPrettyPrinter().writeValueAsString(spec));
        assertThat(ARQUIVO_GERADO).exists();
    }
}

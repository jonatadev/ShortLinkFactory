package com.jonatas.shortlinkfactory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.IDN;
import java.net.URI;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jonatas.shortlinkfactory.repository.CliqueRepository;
import com.jonatas.shortlinkfactory.repository.ShortLinkRepository;

/**
 * Teste OCULTO do banco de bugs (evals/casos/r01-url-caracteres-especiais). O agente não o vê: ele é copiado depois que
 * o agente termina, e o caso conta como resolvido se este teste passar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelogioDeTeste.Config.class)
class OcultoR01UrlCaracteresEspeciaisTest {

    static final Instant INICIO = Instant.parse("2026-03-10T12:00:00Z");
    static final String TIPO_INVALIDA = "urn:shortlinkfactory:erro:requisicao-invalida";
    static final String TIPO_INDISPONIVEL = "urn:shortlinkfactory:erro:link-indisponivel";
    static final String TIPO_NAO_ENCONTRADO = "urn:shortlinkfactory:erro:link-nao-encontrado";

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    RelogioDeTeste relogio;
    @Autowired
    ShortLinkRepository links;
    @Autowired
    CliqueRepository cliques;

    @BeforeEach
    void limpar() {
        cliques.deleteAll();
        links.deleteAll();
        relogio.definir(INICIO);
    }

    ResultActions criar(String corpoJson) throws Exception {
        return mvc.perform(post("/api/links").contentType(MediaType.APPLICATION_JSON).content(corpoJson));
    }

    String criarLink(String corpoJson) throws Exception {
        MvcResult r = criar(corpoJson).andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("codigo").asText();
    }

    ResultActions acessar(String codigo) throws Exception {
        return mvc.perform(get("/" + codigo));
    }

    ResultActions stats(String codigo) throws Exception {
        return mvc.perform(get("/api/links/" + codigo + "/stats"));
    }

    URI destinoDe(String codigo) throws Exception {
        String location = acessar(codigo).andExpect(status().isFound())
                .andReturn().getResponse().getHeader("Location");
        assertThat(location).isNotNull();
        assertThat(location.chars().allMatch(c -> c < 128)).as("Location ASCII: %s", location).isTrue();
        return URI.create(location);
    }

    @Test
    void pipeNaQueryEhAceitoERedirecionaParaOMesmoEndereco() throws Exception {
        String codigo = criarLink("{\"url\": \"https://example.com/busca?filtro=a|b\"}");
        URI destino = destinoDe(codigo);
        assertThat(destino.getHost()).isEqualTo("example.com");
        assertThat(destino.getQuery()).isEqualTo("filtro=a|b");
    }

    @Test
    void chavesNaQuerySaoAceitas() throws Exception {
        String codigo = criarLink("{\"url\": \"https://example.com/produtos?ids={1,2}\"}");
        URI destino = destinoDe(codigo);
        assertThat(destino.getHost()).isEqualTo("example.com");
        assertThat(destino.getQuery()).isEqualTo("ids={1,2}");
    }

    @Test
    void dominioAcentuadoEhAceitoERedirecionaEmPunycode() throws Exception {
        String codigo = criarLink("{\"url\": \"https://münchen.de/\"}");
        URI destino = destinoDe(codigo);
        assertThat(destino.getHost()).isNotNull();
        assertThat(IDN.toUnicode(destino.getHost())).isEqualTo("münchen.de");
    }

    @Test
    void urlsInvalidasContinuamRejeitadas() throws Exception {
        for (String url : new String[] {"ftp://example.com/x", "https:///sem-host", "https://exa mple.com/"}) {
            criar("{\"url\": \"" + url + "\"}").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value(TIPO_INVALIDA));
        }
    }
}

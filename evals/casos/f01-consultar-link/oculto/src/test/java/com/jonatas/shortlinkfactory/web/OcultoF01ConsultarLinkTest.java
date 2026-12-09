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
 * Teste OCULTO do banco de bugs (evals/casos/f01-consultar-link). O agente não o vê: ele é copiado depois que
 * o agente termina, e o caso conta como resolvido se este teste passar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelogioDeTeste.Config.class)
class OcultoF01ConsultarLinkTest {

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

    @Test
    void consultaDevolveOsDadosDoLink() throws Exception {
        String codigo = criarLink("{\"url\": \"https://example.com/a\", \"alias\": \"consulta\", "
                + "\"expiraEm\": \"2026-03-11T00:00:00Z\", \"limiteCliques\": 5}");

        mvc.perform(get("/api/links/" + codigo)).andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo").value("consulta"))
                .andExpect(jsonPath("$.urlCurta").value(org.hamcrest.Matchers.endsWith("/consulta")))
                .andExpect(jsonPath("$.urlOriginal").value("https://example.com/a"))
                .andExpect(jsonPath("$.criadoEm").value("2026-03-10T12:00:00Z"))
                .andExpect(jsonPath("$.expiraEm").value("2026-03-11T00:00:00Z"))
                .andExpect(jsonPath("$.limiteCliques").value(5));
    }

    @Test
    void consultaNaoContaClique() throws Exception {
        String codigo = criarLink("{\"url\": \"https://example.com\", \"limiteCliques\": 1}");
        mvc.perform(get("/api/links/" + codigo)).andExpect(status().isOk());
        mvc.perform(get("/api/links/" + codigo)).andExpect(status().isOk());
        acessar(codigo).andExpect(status().isFound()); // o único clique permitido continua disponível
        mvc.perform(get("/api/links/" + codigo)).andExpect(status().isOk()); // limite atingido: consulta segue ok
        stats(codigo).andExpect(jsonPath("$.totalCliques").value(1));
    }

    @Test
    void codigoInexistenteResponde404() throws Exception {
        mvc.perform(get("/api/links/naoexiste")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value(TIPO_NAO_ENCONTRADO));
    }
}

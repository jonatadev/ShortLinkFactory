package com.jonatas.shortlinkfactory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jonatas.shortlinkfactory.repository.CliqueRepository;
import com.jonatas.shortlinkfactory.repository.ShortLinkRepository;

/** Testes de ponta a ponta dos endpoints, com H2 em memória e relógio controlável. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RelogioDeTeste.Config.class)
class LinkApiIntegrationTest {

    private static final Instant INICIO = Instant.parse("2026-03-10T12:00:00Z");
    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;
    private static final int ACESSOS_SIMULTANEOS = 20;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private RelogioDeTeste relogio;
    @Autowired
    private ShortLinkRepository linkRepository;
    @Autowired
    private CliqueRepository cliqueRepository;

    @BeforeEach
    void limpar() {
        cliqueRepository.deleteAll();
        linkRepository.deleteAll();
        relogio.definir(INICIO);
    }

    private ResultActions criar(String corpoJson) throws Exception {
        return mvc.perform(post("/api/links").contentType(MediaType.APPLICATION_JSON).content(corpoJson));
    }

    /** Cria um link e devolve o código gerado. */
    private String criarLink(String corpoJson) throws Exception {
        String resposta = criar(corpoJson).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode no = json.readTree(resposta);
        return no.get("codigo").asText();
    }

    private ResultActions acessar(String codigo) throws Exception {
        return mvc.perform(get("/" + codigo));
    }

    private ResultActions stats(String codigo) throws Exception {
        return mvc.perform(get("/api/links/" + codigo + "/stats"));
    }

    @Nested
    class CriacaoDeLink {

        @Test
        void criaComCodigoGerado() throws Exception {
            criar("""
                    {"url": "https://example.com/artigo"}
                    """)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.codigo").value(matchesPattern("^[0-9A-Za-z]{6}$")))
                    .andExpect(jsonPath("$.urlCurta").value(matchesPattern("^http://localhost:8080/[0-9A-Za-z]{6}$")))
                    .andExpect(jsonPath("$.urlOriginal").value("https://example.com/artigo"))
                    .andExpect(jsonPath("$.criadoEm").value("2026-03-10T12:00:00Z"))
                    .andExpect(header().string("Location", matchesPattern("^http://localhost:8080/[0-9A-Za-z]{6}$")));
        }

        @Test
        void criaComAliasPersonalizado() throws Exception {
            criar("""
                    {"url": "https://example.com", "alias": "meu-link",
                     "expiraEm": "2026-03-11T12:00:00Z", "limiteCliques": 5}
                    """)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.codigo").value("meu-link"))
                    .andExpect(jsonPath("$.urlCurta").value("http://localhost:8080/meu-link"))
                    .andExpect(jsonPath("$.expiraEm").value("2026-03-11T12:00:00Z"))
                    .andExpect(jsonPath("$.limiteCliques").value(5));
        }

        @Test
        void urlInvalidaRetorna400ComProblemDetail() throws Exception {
            criar("""
                    {"url": "ftp://example.com"}
                    """)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.title").value("Requisição inválida"))
                    .andExpect(jsonPath("$.type").value("urn:shortlinkfactory:erro:requisicao-invalida"))
                    .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("http://")))
                    .andExpect(jsonPath("$.instance").value("/api/links"));
        }

        @Test
        void urlComPipeNaQueryEhCriadaERedirecionaCodificada() throws Exception {
            String codigo = criarLink("""
                    {"url": "https://example.com/busca?filtro=a|b"}
                    """);

            acessar(codigo)
                    .andExpect(status().isFound())
                    .andExpect(header().string("Location", "https://example.com/busca?filtro=a%7Cb"));
        }

        @Test
        void hostComEszettRetorna400ComProblemDetail() throws Exception {
            criar("""
                    {"url": "https://straße.de/"}
                    """)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.type").value("urn:shortlinkfactory:erro:requisicao-invalida"));
        }

        @Test
        void urlAusenteRetorna400() throws Exception {
            criar("{}")
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
        }

        @Test
        void jsonMalformadoRetorna400() throws Exception {
            criar("{\"url\": ")
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
        }

        @Test
        void aliasInvalidoRetorna400() throws Exception {
            criar("""
                    {"url": "https://example.com", "alias": "meu_link"}
                    """)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("3 a 20")));
        }

        @Test
        void aliasReservadoRetorna400() throws Exception {
            criar("""
                    {"url": "https://example.com", "alias": "actuator"}
                    """)
                    .andExpect(status().isBadRequest());
        }

        @Test
        void aliasDuplicadoRetorna409() throws Exception {
            String corpo = """
                    {"url": "https://example.com", "alias": "promo"}
                    """;
            criar(corpo).andExpect(status().isCreated());

            criar(corpo)
                    .andExpect(status().isConflict())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(409))
                    .andExpect(jsonPath("$.title").value("Alias já existe"));
        }

        @Test
        void limiteDeCliquesZeroRetorna400() throws Exception {
            criar("""
                    {"url": "https://example.com", "limiteCliques": 0}
                    """)
                    .andExpect(status().isBadRequest());
        }

        @Test
        void expiracaoNoPassadoRetorna400() throws Exception {
            criar("""
                    {"url": "https://example.com", "expiraEm": "2026-03-10T11:59:59Z"}
                    """)
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    class Redirecionamento {

        @Test
        void redirecionaCom302EContaOClique() throws Exception {
            String codigo = criarLink("""
                    {"url": "https://example.com/destino?x=1"}
                    """);

            acessar(codigo)
                    .andExpect(status().isFound())
                    .andExpect(header().string("Location", "https://example.com/destino?x=1"));

            stats(codigo).andExpect(jsonPath("$.totalCliques").value(1));
            assertThat(cliqueRepository.count()).isEqualTo(1);
        }

        @Test
        void codigoInexistenteRetorna404() throws Exception {
            acessar("naoexiste")
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                    .andExpect(jsonPath("$.title").value("Link não encontrado"));
        }

        @Test
        void linkExpiradoRetorna410() throws Exception {
            String codigo = criarLink("""
                    {"url": "https://example.com", "expiraEm": "2026-03-10T13:00:00Z"}
                    """);
            acessar(codigo).andExpect(status().isFound());

            relogio.avancar(Duration.ofHours(1)); // exatamente o instante de expiração

            acessar(codigo)
                    .andExpect(status().isGone())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(410))
                    .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("expirou")));
            stats(codigo).andExpect(jsonPath("$.totalCliques").value(1));
        }

        @Test
        void limiteDeCliquesAtingidoRetorna410() throws Exception {
            String codigo = criarLink("""
                    {"url": "https://example.com", "limiteCliques": 2}
                    """);

            acessar(codigo).andExpect(status().isFound());
            acessar(codigo).andExpect(status().isFound()); // último permitido
            acessar(codigo)
                    .andExpect(status().isGone())
                    .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("limite")));

            stats(codigo).andExpect(jsonPath("$.totalCliques").value(2));
            assertThat(cliqueRepository.count()).isEqualTo(2);
        }

        @Test
        void caminhoComPontoNaoEhTratadoComoCodigo() throws Exception {
            mvc.perform(get("/favicon.ico")).andExpect(status().isNotFound());
        }

        /** Cliques simultâneos no mesmo link não podem virar 409 nem se perder (Regra 6). */
        @Test
        void cliquesSimultaneosRedirecionamTodosEContamTodos() throws Exception {
            String codigo = criarLink("""
                    {"url": "https://example.com"}
                    """);

            Map<Integer, Long> statusPorQuantidade = acessarAoMesmoTempo(codigo, ACESSOS_SIMULTANEOS);

            assertThat(statusPorQuantidade).isEqualTo(Map.of(302, (long) ACESSOS_SIMULTANEOS));
            stats(codigo).andExpect(jsonPath("$.totalCliques").value(ACESSOS_SIMULTANEOS));
            assertThat(cliqueRepository.count()).isEqualTo(ACESSOS_SIMULTANEOS);
        }

        /** Sob concorrência o limite continua exato: só os N primeiros redirecionam (Regras 5 e 6). */
        @Test
        void cliquesSimultaneosRespeitamOLimite() throws Exception {
            String codigo = criarLink("""
                    {"url": "https://example.com", "limiteCliques": 5}
                    """);

            Map<Integer, Long> statusPorQuantidade = acessarAoMesmoTempo(codigo, ACESSOS_SIMULTANEOS);

            assertThat(statusPorQuantidade).isEqualTo(Map.of(302, 5L, 410, (long) ACESSOS_SIMULTANEOS - 5));
            stats(codigo).andExpect(jsonPath("$.totalCliques").value(5));
            assertThat(cliqueRepository.count()).isEqualTo(5);
        }

        /** Dispara {@code quantidade} acessos ao mesmo tempo e conta as respostas por status HTTP. */
        private Map<Integer, Long> acessarAoMesmoTempo(String codigo, int quantidade) throws Exception {
            ExecutorService executor = Executors.newFixedThreadPool(quantidade);
            try {
                CountDownLatch largada = new CountDownLatch(1);
                List<Future<Integer>> respostas = new ArrayList<>();
                for (int i = 0; i < quantidade; i++) {
                    respostas.add(executor.submit(() -> {
                        largada.await();
                        return acessar(codigo).andReturn().getResponse().getStatus();
                    }));
                }
                largada.countDown();
                List<Integer> status = new ArrayList<>();
                for (Future<Integer> resposta : respostas) {
                    status.add(resposta.get(30, TimeUnit.SECONDS));
                }
                return status.stream().collect(Collectors.groupingBy(s -> s, TreeMap::new, Collectors.counting()));
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Nested
    class Estatisticas {

        @Test
        void agrupaCliquesPorDiaNoFusoDeSaoPaulo() throws Exception {
            relogio.definir(Instant.parse("2026-03-10T02:00:00Z")); // 09/03 23:00 em SP
            String codigo = criarLink("""
                    {"url": "https://example.com"}
                    """);

            acessar(codigo).andExpect(status().isFound());            // 09/03 23:00 SP
            relogio.avancar(Duration.ofMinutes(59).plusSeconds(59));
            acessar(codigo).andExpect(status().isFound());            // 09/03 23:59:59 SP
            relogio.avancar(Duration.ofSeconds(1));
            acessar(codigo).andExpect(status().isFound());            // 10/03 00:00:00 SP

            stats(codigo)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.codigo").value(codigo))
                    .andExpect(jsonPath("$.urlOriginal").value("https://example.com"))
                    .andExpect(jsonPath("$.totalCliques").value(3))
                    .andExpect(jsonPath("$.cliquesPorDia.length()").value(2))
                    .andExpect(jsonPath("$.cliquesPorDia[0].data").value("2026-03-09"))
                    .andExpect(jsonPath("$.cliquesPorDia[0].cliques").value(2))
                    .andExpect(jsonPath("$.cliquesPorDia[1].data").value("2026-03-10"))
                    .andExpect(jsonPath("$.cliquesPorDia[1].cliques").value(1));
        }

        @Test
        void linkSemCliques() throws Exception {
            String codigo = criarLink("""
                    {"url": "https://example.com"}
                    """);

            stats(codigo)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalCliques").value(0))
                    .andExpect(jsonPath("$.cliquesPorDia").isEmpty());
        }

        @Test
        void codigoInexistenteRetorna404() throws Exception {
            stats("naoexiste").andExpect(status().isNotFound());
        }
    }

    @Test
    void healthCheckEstaUp() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}

package com.jonatas.shortlinkfactory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jonatas.shortlinkfactory.domain.Clique;
import com.jonatas.shortlinkfactory.domain.ShortLink;
import com.jonatas.shortlinkfactory.dto.CliquesPorDia;
import com.jonatas.shortlinkfactory.dto.CriarLinkRequest;
import com.jonatas.shortlinkfactory.repository.CliqueRepository;
import com.jonatas.shortlinkfactory.repository.ShortLinkRepository;

/**
 * Conformidade com a especificação formal em Lean ({@code formal/}).
 *
 * <p>Os vetores em {@code src/test/resources/conformidade/vetores.json} são gerados pelo modelo
 * Lean ({@code lake exe vetores}), sobre o qual as regras estão provadas como teoremas. Este teste
 * confere que o {@link ShortLinkService} dá exatamente as mesmas respostas. Não edite o JSON à
 * mão: mude o modelo, rode {@code lake exe vetores} e prove os teoremas de novo.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Conformidade com o modelo Lean (formal/)")
class ConformidadeLeanTest {

    private static final JsonNode VETORES = carregar();
    private static final String CODIGO = "abc123";
    private static final String URL = "https://example.com/pagina";
    private static final Instant CRIADO_EM = Instant.parse("2026-01-01T00:00:00Z");

    @Mock
    private ShortLinkRepository linkRepository;
    @Mock
    private CliqueRepository cliqueRepository;
    @Mock
    private GeradorDeCodigo geradorDeCodigo;

    private static JsonNode carregar() {
        try (InputStream in = ConformidadeLeanTest.class.getResourceAsStream("/conformidade/vetores.json")) {
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Stream<Named<JsonNode>> secao(String nome) {
        JsonNode itens = VETORES.get(nome);
        return IntStream.range(0, itens.size()).mapToObj(i -> Named.of(nome + " #" + i, itens.get(i)));
    }

    private ShortLinkService servicoEm(Instant agora) {
        return new ShortLinkService(linkRepository, cliqueRepository, geradorDeCodigo,
                Clock.fixed(agora, ZoneOffset.UTC));
    }

    private static Instant instante(JsonNode n) {
        return n.isNull() ? null : Instant.ofEpochMilli(n.asLong());
    }

    private static List<String> textos(JsonNode n) {
        List<String> lista = new ArrayList<>();
        n.forEach(x -> lista.add(x.asText()));
        return lista;
    }

    private static List<Instant> instantes(JsonNode n) {
        List<Instant> lista = new ArrayList<>();
        n.forEach(x -> lista.add(instante(x)));
        return lista;
    }

    static Stream<Named<JsonNode>> redirecionamentos() {
        return secao("redirecionamentos");
    }

    /** Regras 4, 5 e 6: a resposta de cada acesso, o contador e os cliques gravados. */
    @ParameterizedTest(name = "{0}")
    @MethodSource
    void redirecionamentos(JsonNode v) {
        Integer limite = v.get("limite").isNull() ? null : v.get("limite").asInt();
        ShortLink link = new ShortLink(CODIGO, URL, CRIADO_EM, instante(v.get("expiraEm")), limite);
        when(linkRepository.findByCodigo(CODIGO)).thenReturn(Optional.of(link));

        List<String> resultados = new ArrayList<>();
        for (Instant acesso : instantes(v.get("acessos"))) {
            try {
                servicoEm(acesso).resolverParaRedirecionamento(CODIGO);
                resultados.add("redireciona");
            } catch (LinkExpiradoException e) {
                resultados.add("expirado");
            } catch (LimiteDeCliquesAtingidoException e) {
                resultados.add("limiteAtingido");
            }
        }

        assertThat(resultados).as("respostas, na ordem dos acessos").isEqualTo(textos(v.get("resultados")));
        assertThat(link.getTotalCliques()).as("totalCliques").isEqualTo(v.get("totalCliques").asLong());
        List<Instant> esperados = instantes(v.get("instantesDosCliques"));
        ArgumentCaptor<Clique> cliques = ArgumentCaptor.forClass(Clique.class);
        verify(cliqueRepository, times(esperados.size())).save(cliques.capture());
        assertThat(cliques.getAllValues()).extracting(Clique::getOcorridoEm)
                .as("instantes dos cliques gravados").isEqualTo(esperados);
    }

    static Stream<Named<JsonNode>> estatisticas() {
        return secao("estatisticas");
    }

    /** Regra 7: cliques por dia no fuso de São Paulo. */
    @ParameterizedTest(name = "{0}")
    @MethodSource
    void estatisticas(JsonNode v) {
        ShortLink link = new ShortLink(CODIGO, URL, CRIADO_EM, null, null);
        when(linkRepository.findByCodigo(CODIGO)).thenReturn(Optional.of(link));
        List<Clique> cliques = instantes(v.get("cliques")).stream().map(t -> new Clique(link, t)).toList();
        when(cliqueRepository.findByLinkOrderByOcorridoEmAsc(link)).thenReturn(cliques);

        List<CliquesPorDia> esperado = new ArrayList<>();
        v.get("porDia").forEach(d -> esperado.add(
                new CliquesPorDia(LocalDate.ofEpochDay(d.get("dia").asLong()), d.get("cliques").asLong())));

        assertThat(servicoEm(CRIADO_EM).estatisticas(CODIGO).cliquesPorDia()).isEqualTo(esperado);
    }

    static Stream<Named<JsonNode>> aliases() {
        return secao("aliases");
    }

    /** Regra 2: aliases reservados, sem diferenciar maiúsculas. */
    @ParameterizedTest(name = "{0}")
    @MethodSource
    void aliases(JsonNode v) {
        when(linkRepository.save(any(ShortLink.class))).thenAnswer(inv -> inv.getArgument(0));
        CriarLinkRequest pedido = new CriarLinkRequest(URL, v.get("alias").asText(), null, null);

        if (v.get("reservado").asBoolean()) {
            assertThatThrownBy(() -> servicoEm(CRIADO_EM).criar(pedido)).isInstanceOf(AliasInvalidoException.class);
        } else {
            assertThatCode(() -> servicoEm(CRIADO_EM).criar(pedido)).doesNotThrowAnyException();
        }
    }

    static Stream<Named<JsonNode>> criacao() {
        return secao("criacao");
    }

    /** Regra complementar: na criação, {@code expiraEm} precisa estar no futuro. */
    @ParameterizedTest(name = "{0}")
    @MethodSource
    void criacao(JsonNode v) {
        when(linkRepository.save(any(ShortLink.class))).thenAnswer(inv -> inv.getArgument(0));
        when(geradorDeCodigo.gerar()).thenReturn(CODIGO);
        CriarLinkRequest pedido = new CriarLinkRequest(URL, null, instante(v.get("expiraEm")), null);
        ShortLinkService servico = servicoEm(instante(v.get("agora")));

        if (v.get("valida").asBoolean()) {
            assertThatCode(() -> servico.criar(pedido)).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> servico.criar(pedido)).isInstanceOf(ParametroInvalidoException.class);
        }
    }
}

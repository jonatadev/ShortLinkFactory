package com.jonatas.shortlinkfactory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.jonatas.shortlinkfactory.domain.Clique;
import com.jonatas.shortlinkfactory.domain.ShortLink;
import com.jonatas.shortlinkfactory.dto.CliquesPorDia;
import com.jonatas.shortlinkfactory.dto.CriarLinkRequest;
import com.jonatas.shortlinkfactory.dto.EstatisticasResponse;
import com.jonatas.shortlinkfactory.repository.CliqueRepository;
import com.jonatas.shortlinkfactory.repository.ShortLinkRepository;

@ExtendWith(MockitoExtension.class)
class ShortLinkServiceTest {

    /** "Agora" fixo de todos os testes: 10/03/2026 12:00 UTC (09:00 em São Paulo). */
    private static final Instant AGORA = Instant.parse("2026-03-10T12:00:00Z");
    private static final String URL = "https://example.com/pagina?q=1";

    @Mock
    private ShortLinkRepository linkRepository;
    @Mock
    private CliqueRepository cliqueRepository;
    @Mock
    private GeradorDeCodigo geradorDeCodigo;

    private ShortLinkService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(AGORA, ZoneOffset.UTC);
        service = new ShortLinkService(linkRepository, cliqueRepository, geradorDeCodigo, clock);
    }

    private void saveDevolveOProprioLink() {
        when(linkRepository.save(any(ShortLink.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static CriarLinkRequest pedido(String url) {
        return new CriarLinkRequest(url, null, null, null);
    }

    private static CriarLinkRequest pedidoComAlias(String alias) {
        return new CriarLinkRequest(URL, alias, null, null);
    }

    private void linkExistente(ShortLink link) {
        when(linkRepository.findByCodigo(link.getCodigo())).thenReturn(Optional.of(link));
    }

    @Nested
    @DisplayName("Regra 1: URL original válida com http:// ou https://")
    class ValidacaoDeUrl {

        @ParameterizedTest
        @ValueSource(strings = {
                "http://example.com",
                "https://example.com",
                "https://sub.example.com.br/caminho/longo?a=1&b=2#ancora",
                "http://localhost:8080/x",
                "HTTPS://EXAMPLE.COM"
        })
        void aceitaUrlsHttpEHttps(String url) {
            when(geradorDeCodigo.gerar()).thenReturn("abc123");
            saveDevolveOProprioLink();

            ShortLink link = service.criar(pedido(url));

            assertThat(link.getUrlOriginal()).isEqualTo(url);
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "https://example.com/busca?filtro=a|b",
                "https://example.com/produtos?ids={1,2}",
                "https://münchen.de/",
                "https://example.com/caminho/ação"
        })
        void aceitaUrlsComCaracteresNaoCodificadosEDominioIdn(String url) {
            when(geradorDeCodigo.gerar()).thenReturn("abc123");
            saveDevolveOProprioLink();

            ShortLink link = service.criar(pedido(url));

            assertThat(link.getUrlOriginal()).isEqualTo(url);
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "https://straße.de/",
                "https://ταςτ.gr/",
                "https://exam‍ple.com/",
                "https://exam‌ple.com/"
        })
        void rejeitaHostComCaracteresQueOIdna2003Troca(String url) {
            assertThatThrownBy(() -> service.criar(pedido(url)))
                    .isInstanceOf(UrlInvalidaException.class);
            verify(linkRepository, never()).save(any());
        }

        @Test
        void aceitaEszettNoCaminho() {
            when(geradorDeCodigo.gerar()).thenReturn("abc123");
            saveDevolveOProprioLink();

            ShortLink link = service.criar(pedido("https://example.com/straße"));

            assertThat(link.getUrlOriginal()).isEqualTo("https://example.com/straße");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {
                "   ",
                "example.com",
                "www.example.com",
                "ftp://example.com/arquivo",
                "javascript:alert(1)",
                "mailto:alguem@example.com",
                "http://",
                "https:///sem-host",
                "http://exa mple.com",
                "//example.com"
        })
        void rejeitaUrlsInvalidas(String url) {
            assertThatThrownBy(() -> service.criar(pedido(url)))
                    .isInstanceOf(UrlInvalidaException.class);
            verify(linkRepository, never()).save(any());
        }

        @Test
        void rejeitaUrlAcimaDoTamanhoMaximo() {
            String url = "https://example.com/" + "a".repeat(ShortLinkService.TAMANHO_MAXIMO_URL);

            assertThatThrownBy(() -> service.criar(pedido(url)))
                    .isInstanceOf(UrlInvalidaException.class);
        }
    }

    @Nested
    @DisplayName("Regra 2: código gerado ou alias personalizado")
    class CodigoEAlias {

        @Test
        void geraCodigoQuandoAliasNaoInformado() {
            when(geradorDeCodigo.gerar()).thenReturn("aZ09xy");
            saveDevolveOProprioLink();

            ShortLink link = service.criar(pedido(URL));

            assertThat(link.getCodigo()).isEqualTo("aZ09xy");
            assertThat(link.getCriadoEm()).isEqualTo(AGORA);
            assertThat(link.getTotalCliques()).isZero();
        }

        @Test
        void aliasVazioEquivaleAAliasAusente() {
            when(geradorDeCodigo.gerar()).thenReturn("aZ09xy");
            saveDevolveOProprioLink();

            ShortLink link = service.criar(pedidoComAlias(""));

            assertThat(link.getCodigo()).isEqualTo("aZ09xy");
        }

        @Test
        void tentaNovamenteQuandoCodigoGeradoJaExiste() {
            when(geradorDeCodigo.gerar()).thenReturn("ocupad", "livre1");
            when(linkRepository.existsByCodigo("ocupad")).thenReturn(true);
            when(linkRepository.existsByCodigo("livre1")).thenReturn(false);
            saveDevolveOProprioLink();

            ShortLink link = service.criar(pedido(URL));

            assertThat(link.getCodigo()).isEqualTo("livre1");
        }

        @Test
        void desisteAposMaximoDeTentativasDeGeracao() {
            when(geradorDeCodigo.gerar()).thenReturn("ocupad");
            when(linkRepository.existsByCodigo("ocupad")).thenReturn(true);

            assertThatThrownBy(() -> service.criar(pedido(URL)))
                    .isInstanceOf(IllegalStateException.class);
            verify(geradorDeCodigo, times(ShortLinkService.MAX_TENTATIVAS_GERACAO)).gerar();
            verify(linkRepository, never()).save(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "abc",                     // mínimo: 3
                "abcdefghijklmnopqrst",    // máximo: 20
                "meu-link",
                "Promo-2026",
                "123",
                "---"
        })
        void aceitaAliasValido(String alias) {
            saveDevolveOProprioLink();

            ShortLink link = service.criar(pedidoComAlias(alias));

            assertThat(link.getCodigo()).isEqualTo(alias);
            verify(geradorDeCodigo, never()).gerar();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "ab",                      // curto demais
                "abcdefghijklmnopqrstu",   // 21 caracteres
                "meu_link",                // underscore
                "meu link",                // espaço
                "   ",                     // só espaços
                "ação",                    // acentos
                "link.com",                // ponto
                "a/b/c",                   // barra
                "abc?x=1",                 // interrogação
                "emoji😀"
        })
        void rejeitaAliasComFormatoInvalido(String alias) {
            assertThatThrownBy(() -> service.criar(pedidoComAlias(alias)))
                    .isInstanceOf(AliasInvalidoException.class);
            verify(linkRepository, never()).save(any());
        }

        @ParameterizedTest
        @ValueSource(strings = {"api", "API", "actuator", "error"})
        void rejeitaAliasReservado(String alias) {
            assertThatThrownBy(() -> service.criar(pedidoComAlias(alias)))
                    .isInstanceOf(AliasInvalidoException.class)
                    .hasMessageContaining("reservado");
        }
    }

    @Nested
    @DisplayName("Regra 3: alias duplicado é rejeitado")
    class AliasDuplicado {

        @Test
        void rejeitaAliasJaExistente() {
            when(linkRepository.existsByCodigo("meu-link")).thenReturn(true);

            assertThatThrownBy(() -> service.criar(pedidoComAlias("meu-link")))
                    .isInstanceOf(AliasDuplicadoException.class)
                    .hasMessageContaining("meu-link");
            verify(linkRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Parâmetros opcionais na criação")
    class ParametrosOpcionais {

        @Test
        void guardaExpiracaoELimite() {
            when(geradorDeCodigo.gerar()).thenReturn("abc123");
            saveDevolveOProprioLink();
            Instant expira = AGORA.plus(Duration.ofDays(1));

            ShortLink link = service.criar(new CriarLinkRequest(URL, null, expira, 10));

            assertThat(link.getExpiraEm()).isEqualTo(expira);
            assertThat(link.getLimiteCliques()).isEqualTo(10);
        }

        @Test
        void aceitaExpiracaoUmNanossegundoNoFuturo() {
            when(geradorDeCodigo.gerar()).thenReturn("abc123");
            saveDevolveOProprioLink();

            ShortLink link = service.criar(new CriarLinkRequest(URL, null, AGORA.plusNanos(1), null));

            assertThat(link.getExpiraEm()).isEqualTo(AGORA.plusNanos(1));
        }

        @Test
        void rejeitaExpiracaoIgualAAgora() {
            assertThatThrownBy(() -> service.criar(new CriarLinkRequest(URL, null, AGORA, null)))
                    .isInstanceOf(ParametroInvalidoException.class);
        }

        @Test
        void rejeitaExpiracaoNoPassado() {
            assertThatThrownBy(() -> service.criar(new CriarLinkRequest(URL, null, AGORA.minusSeconds(1), null)))
                    .isInstanceOf(ParametroInvalidoException.class);
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -1})
        void rejeitaLimiteDeCliquesMenorQueUm(int limite) {
            assertThatThrownBy(() -> service.criar(new CriarLinkRequest(URL, null, null, limite)))
                    .isInstanceOf(ParametroInvalidoException.class);
        }

        @Test
        void aceitaLimiteDeUmClique() {
            when(geradorDeCodigo.gerar()).thenReturn("abc123");
            saveDevolveOProprioLink();

            ShortLink link = service.criar(new CriarLinkRequest(URL, null, null, 1));

            assertThat(link.getLimiteCliques()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Redirecionamento: Regras 4, 5 e 6")
    class Redirecionamento {

        @Test
        void codigoInexistenteLancaNaoEncontrado() {
            when(linkRepository.findByCodigo("nada")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.resolverParaRedirecionamento("nada"))
                    .isInstanceOf(LinkNaoEncontradoException.class);
        }

        @ParameterizedTest
        @CsvSource(delimiter = ' ', value = {
                "https://example.com/busca?filtro=a|b https://example.com/busca?filtro=a%7Cb",
                "https://example.com/produtos?ids={1,2} https://example.com/produtos?ids=%7B1,2%7D",
                "https://münchen.de/ https://xn--mnchen-3ya.de/"
        })
        void devolveDestinoValidoParaLocation(String original, String esperado) {
            ShortLink link = new ShortLink("abc123", original, AGORA.minusSeconds(60), null, null);
            linkExistente(link);

            String destino = service.resolverParaRedirecionamento("abc123");

            assertThat(destino).isEqualTo(esperado);
            assertThat(java.net.URI.create(destino).getHost()).isNotBlank();
        }

        @Test
        void redirecionamentoIncrementaContadorERegistraClique() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(60), null, null);
            linkExistente(link);

            String destino = service.resolverParaRedirecionamento("abc123");

            assertThat(destino).isEqualTo(URL);
            assertThat(link.getTotalCliques()).isEqualTo(1);
            verify(linkRepository).save(link);
            ArgumentCaptor<Clique> clique = ArgumentCaptor.forClass(Clique.class);
            verify(cliqueRepository).save(clique.capture());
            assertThat(clique.getValue().getLink()).isSameAs(link);
            assertThat(clique.getValue().getOcorridoEm()).isEqualTo(AGORA);
        }

        @Test
        void linkQueExpiraExatamenteAgoraEstaExpirado() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(60), AGORA, null);
            linkExistente(link);

            assertThatThrownBy(() -> service.resolverParaRedirecionamento("abc123"))
                    .isInstanceOf(LinkExpiradoException.class);
            assertThat(link.getTotalCliques()).isZero();
            verify(cliqueRepository, never()).save(any());
        }

        @Test
        void linkQueExpiraUmNanossegundoDepoisAindaRedireciona() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(60), AGORA.plusNanos(1), null);
            linkExistente(link);

            assertThat(service.resolverParaRedirecionamento("abc123")).isEqualTo(URL);
            assertThat(link.getTotalCliques()).isEqualTo(1);
        }

        @Test
        void linkJaExpiradoRetornaExpirado() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(3600), AGORA.minusSeconds(1), null);
            linkExistente(link);

            assertThatThrownBy(() -> service.resolverParaRedirecionamento("abc123"))
                    .isInstanceOf(LinkExpiradoException.class);
        }

        @Test
        void ultimoCliquePermitidoRedirecionaEAtingeOLimite() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(60), null, 3);
            link.registrarClique();
            link.registrarClique(); // 2 de 3
            linkExistente(link);

            assertThat(service.resolverParaRedirecionamento("abc123")).isEqualTo(URL);
            assertThat(link.getTotalCliques()).isEqualTo(3);
            assertThat(link.atingiuLimiteDeCliques()).isTrue();
            verify(cliqueRepository).save(any(Clique.class));
        }

        @Test
        void cliqueAposAtingirLimiteRetornaLimiteAtingido() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(60), null, 1);
            link.registrarClique(); // 1 de 1
            linkExistente(link);

            assertThatThrownBy(() -> service.resolverParaRedirecionamento("abc123"))
                    .isInstanceOf(LimiteDeCliquesAtingidoException.class);
            assertThat(link.getTotalCliques()).isEqualTo(1);
            verify(cliqueRepository, never()).save(any());
            verify(linkRepository, never()).save(any());
        }

        @Test
        void travaOLinkAntesDeContarOClique() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(60), null, null);
            linkExistente(link);

            service.resolverParaRedirecionamento("abc123");

            InOrder ordem = inOrder(linkRepository, cliqueRepository);
            ordem.verify(linkRepository).travarParaAtualizar(link);
            ordem.verify(linkRepository).save(link);
            ordem.verify(cliqueRepository).save(any(Clique.class));
        }

        /** Outro acesso usou o último clique enquanto este esperava a trava: o limite vale o relido. */
        @Test
        void limiteUsaOContadorRelidoNaTrava() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(60), null, 1);
            linkExistente(link); // lido com 0 de 1
            doAnswer(inv -> {
                inv.<ShortLink>getArgument(0).registrarClique(); // o banco já tinha 1 de 1
                return null;
            }).when(linkRepository).travarParaAtualizar(link);

            assertThatThrownBy(() -> service.resolverParaRedirecionamento("abc123"))
                    .isInstanceOf(LimiteDeCliquesAtingidoException.class);
            verify(linkRepository, never()).save(any());
            verify(cliqueRepository, never()).save(any());
        }

        @Test
        void expiracaoTemPrioridadeSobreLimite() {
            ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(60), AGORA, 1);
            link.registrarClique();
            linkExistente(link);

            assertThatThrownBy(() -> service.resolverParaRedirecionamento("abc123"))
                    .isInstanceOf(LinkExpiradoException.class);
        }
    }

    @Nested
    @DisplayName("Regra 7: estatísticas no fuso America/Sao_Paulo")
    class Estatisticas {

        private final ShortLink link = new ShortLink("abc123", URL, AGORA.minusSeconds(86400 * 3), null, 50);

        private Clique cliqueEm(String instante) {
            return new Clique(link, Instant.parse(instante));
        }

        @Test
        void codigoInexistenteLancaNaoEncontrado() {
            when(linkRepository.findByCodigo("nada")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.estatisticas("nada"))
                    .isInstanceOf(LinkNaoEncontradoException.class);
        }

        @Test
        void semCliquesDevolveListaVazia() {
            linkExistente(link);
            when(cliqueRepository.findByLinkOrderByOcorridoEmAsc(link)).thenReturn(List.of());

            EstatisticasResponse stats = service.estatisticas("abc123");

            assertThat(stats.totalCliques()).isZero();
            assertThat(stats.cliquesPorDia()).isEmpty();
            assertThat(stats.codigo()).isEqualTo("abc123");
            assertThat(stats.urlOriginal()).isEqualTo(URL);
            assertThat(stats.limiteCliques()).isEqualTo(50);
        }

        @Test
        void viradaDoDiaUsaFusoDeSaoPauloENaoUtc() {
            // São Paulo = UTC-3. 02:59:59Z ainda é dia 09 em SP; 03:00:00Z já é dia 10.
            linkExistente(link);
            when(cliqueRepository.findByLinkOrderByOcorridoEmAsc(link)).thenReturn(List.of(
                    cliqueEm("2026-03-10T02:59:59Z"),
                    cliqueEm("2026-03-10T03:00:00Z")));

            EstatisticasResponse stats = service.estatisticas("abc123");

            assertThat(stats.cliquesPorDia()).containsExactly(
                    new CliquesPorDia(LocalDate.of(2026, 3, 9), 1),
                    new CliquesPorDia(LocalDate.of(2026, 3, 10), 1));
        }

        @Test
        void cliqueDasVinteEDuasHorasEmSaoPauloContaNoMesmoDiaMesmoSendoOutroDiaEmUtc() {
            // 2026-03-11T01:00Z = 10/03 22:00 em SP
            linkExistente(link);
            when(cliqueRepository.findByLinkOrderByOcorridoEmAsc(link)).thenReturn(List.of(
                    cliqueEm("2026-03-10T12:00:00Z"),
                    cliqueEm("2026-03-11T01:00:00Z")));

            EstatisticasResponse stats = service.estatisticas("abc123");

            assertThat(stats.cliquesPorDia()).containsExactly(
                    new CliquesPorDia(LocalDate.of(2026, 3, 10), 2));
        }

        @Test
        void agrupaEOrdenaPorDataCrescente() {
            link.registrarClique();
            link.registrarClique();
            link.registrarClique();
            link.registrarClique();
            linkExistente(link);
            when(cliqueRepository.findByLinkOrderByOcorridoEmAsc(link)).thenReturn(List.of(
                    cliqueEm("2026-03-08T15:00:00Z"),
                    cliqueEm("2026-03-10T15:00:00Z"),
                    cliqueEm("2026-03-08T16:00:00Z"),
                    cliqueEm("2026-03-10T16:00:00Z")));

            EstatisticasResponse stats = service.estatisticas("abc123");

            assertThat(stats.totalCliques()).isEqualTo(4);
            assertThat(stats.cliquesPorDia()).containsExactly(
                    new CliquesPorDia(LocalDate.of(2026, 3, 8), 2),
                    new CliquesPorDia(LocalDate.of(2026, 3, 10), 2));
        }
    }

    @Test
    void naoConsultaRepositorioQuandoUrlEInvalida() {
        assertThatThrownBy(() -> service.criar(pedido("invalida")))
                .isInstanceOf(UrlInvalidaException.class);
        verify(linkRepository, never()).existsByCodigo(anyString());
    }
}

package com.jonatas.shortlinkfactory.service;

import java.net.IDN;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jonatas.shortlinkfactory.domain.Clique;
import com.jonatas.shortlinkfactory.domain.ShortLink;
import com.jonatas.shortlinkfactory.dto.CliquesPorDia;
import com.jonatas.shortlinkfactory.dto.CriarLinkRequest;
import com.jonatas.shortlinkfactory.dto.EstatisticasResponse;
import com.jonatas.shortlinkfactory.repository.CliqueRepository;
import com.jonatas.shortlinkfactory.repository.ShortLinkRepository;

/**
 * Regras de negócio do encurtador. Cada regra está documentada no método que a aplica
 * e numerada como no README (Regras 1 a 7).
 */
@Service
public class ShortLinkService {

    /** Fuso usado para agrupar cliques por dia (Regra 7). */
    public static final ZoneId FUSO_ESTATISTICAS = ZoneId.of("America/Sao_Paulo");

    /** Regra 2: alias com 3 a 20 caracteres, apenas letras ASCII, números e hífen. */
    static final Pattern FORMATO_ALIAS = Pattern.compile("^[A-Za-z0-9-]{3,20}$");

    /** Aliases que colidiriam com rotas da própria aplicação. Comparação sem diferenciar maiúsculas. */
    static final Set<String> ALIASES_RESERVADOS = Set.of("api", "actuator", "error");

    static final int TAMANHO_MAXIMO_URL = 2048;
    private static final Pattern URL_HTTP =
            Pattern.compile("^(https?)://([^/?#]*)(.*)$", Pattern.CASE_INSENSITIVE);
    static final int MAX_TENTATIVAS_GERACAO = 5;

    private final ShortLinkRepository linkRepository;
    private final CliqueRepository cliqueRepository;
    private final GeradorDeCodigo geradorDeCodigo;
    private final Clock clock;

    public ShortLinkService(ShortLinkRepository linkRepository,
                            CliqueRepository cliqueRepository,
                            GeradorDeCodigo geradorDeCodigo,
                            Clock clock) {
        this.linkRepository = linkRepository;
        this.cliqueRepository = cliqueRepository;
        this.geradorDeCodigo = geradorDeCodigo;
        this.clock = clock;
    }

    /** Cria um link aplicando as Regras 1, 2 e 3. */
    @Transactional
    public ShortLink criar(CriarLinkRequest pedido) {
        Instant agora = Instant.now(clock);

        validarUrl(pedido.url());
        validarLimiteCliques(pedido.limiteCliques());
        validarExpiracao(pedido.expiraEm(), agora);

        String codigo = temAlias(pedido.alias())
                ? reservarAlias(pedido.alias())
                : gerarCodigoLivre();

        ShortLink link = new ShortLink(codigo, pedido.url(), agora, pedido.expiraEm(), pedido.limiteCliques());
        return linkRepository.save(link);
    }

    /**
     * Resolve o código para redirecionamento (Regras 4, 5 e 6).
     * Só incrementa o contador e registra o clique se o link estiver disponível.
     *
     * @return a URL original para onde redirecionar
     */
    @Transactional
    public String resolverParaRedirecionamento(String codigo) {
        Instant agora = Instant.now(clock);
        ShortLink link = buscar(codigo);
        // Cliques simultâneos no mesmo link: trava a linha e relê o contador antes de checar
        // o limite, para não perder incrementos nem devolver 409 por conflito de versão.
        linkRepository.travarParaAtualizar(link);

        if (link.estaExpirado(agora)) {
            throw new LinkExpiradoException(codigo);
        }
        if (link.atingiuLimiteDeCliques()) {
            throw new LimiteDeCliquesAtingidoException(codigo);
        }

        link.registrarClique();
        linkRepository.save(link);
        cliqueRepository.save(new Clique(link, agora));
        return paraLocation(link.getUrlOriginal());
    }

    /** Regra 7: total de cliques e cliques por dia no fuso America/Sao_Paulo. */
    @Transactional(readOnly = true)
    public EstatisticasResponse estatisticas(String codigo) {
        ShortLink link = buscar(codigo);

        Map<LocalDate, Long> porDia = cliqueRepository.findByLinkOrderByOcorridoEmAsc(link).stream()
                .collect(Collectors.groupingBy(
                        clique -> LocalDate.ofInstant(clique.getOcorridoEm(), FUSO_ESTATISTICAS),
                        TreeMap::new,
                        Collectors.counting()));

        List<CliquesPorDia> cliquesPorDia = porDia.entrySet().stream()
                .map(e -> new CliquesPorDia(e.getKey(), e.getValue()))
                .toList();

        return new EstatisticasResponse(
                link.getCodigo(),
                link.getUrlOriginal(),
                link.getCriadoEm(),
                link.getExpiraEm(),
                link.getLimiteCliques(),
                link.getTotalCliques(),
                cliquesPorDia);
    }

    private ShortLink buscar(String codigo) {
        return linkRepository.findByCodigo(codigo)
                .orElseThrow(() -> new LinkNaoEncontradoException(codigo));
    }

    /** Regra 1: URL absoluta, esquema http ou https e com host. */
    private void validarUrl(String url) {
        if (url == null || url.isBlank() || url.length() > TAMANHO_MAXIMO_URL) {
            throw new UrlInvalidaException(url);
        }
        if (paraLocation(url) == null) {
            throw new UrlInvalidaException(url);
        }
    }

    /**
     * Converte a URL para uma forma válida em um cabeçalho Location: codifica em
     * percentual caracteres como | { } e não-ASCII, e converte o host IDN para punycode.
     * Devolve null se a URL não for http/https absoluta com host.
     */
    static String paraLocation(String url) {
        if (url == null) {
            return null;
        }
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                return null;
            }
        }
        Matcher m = URL_HTTP.matcher(url);
        if (!m.matches()) {
            return null;
        }
        String autoridade = m.group(2);
        int arroba = autoridade.lastIndexOf('@');
        String info = autoridade.substring(0, arroba + 1);
        String host = autoridade.substring(arroba + 1);
        String porta = "";
        int doisPontos = host.lastIndexOf(':');
        if (doisPontos >= 0 && host.indexOf(']') < doisPontos) {
            porta = host.substring(doisPontos);
            host = host.substring(0, doisPontos);
        }
        if (host.isBlank()) {
            return null;
        }
        if (!host.startsWith("[")) {
            // IDNA2003 (java.net.IDN) troca ß, ς e remove U+200C/U+200D, apontando para
            // outro domínio. Em vez de converter, recusamos.
            if (host.indexOf('ß') >= 0 || host.indexOf('ς') >= 0
                    || host.indexOf('‌') >= 0 || host.indexOf('‍') >= 0) {
                return null;
            }
            try {
                host = IDN.toASCII(host, IDN.ALLOW_UNASSIGNED);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        String normalizada = m.group(1) + "://" + codificar(info) + host + porta + codificar(m.group(3));
        try {
            URI uri = new URI(normalizada);
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                return null;
            }
        } catch (URISyntaxException e) {
            return null;
        }
        return normalizada;
    }

    private static String codificar(String texto) {
        StringBuilder sb = new StringBuilder();
        for (byte b : texto.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if (c > 0x7E || "|{}^`\\\"<>".indexOf(c) >= 0) {
                sb.append('%').append(String.format("%02X", c));
            } else {
                sb.append((char) c);
            }
        }
        return sb.toString();
    }

    private void validarLimiteCliques(Integer limiteCliques) {
        if (limiteCliques != null && limiteCliques < 1) {
            throw new ParametroInvalidoException("limiteCliques deve ser maior ou igual a 1.");
        }
    }

    private void validarExpiracao(Instant expiraEm, Instant agora) {
        if (expiraEm != null && !expiraEm.isAfter(agora)) {
            throw new ParametroInvalidoException("expiraEm deve estar no futuro.");
        }
    }

    private boolean temAlias(String alias) {
        return alias != null && !alias.isEmpty();
    }

    /** Regras 2 e 3: valida o formato do alias e rejeita duplicados. */
    private String reservarAlias(String alias) {
        if (!FORMATO_ALIAS.matcher(alias).matches()) {
            throw new AliasInvalidoException(
                    "Alias inválido: use de 3 a 20 caracteres, apenas letras, números e hífen.");
        }
        if (ALIASES_RESERVADOS.contains(alias.toLowerCase(Locale.ROOT))) {
            throw new AliasInvalidoException("O alias \"" + alias + "\" é reservado.");
        }
        if (linkRepository.existsByCodigo(alias)) {
            throw new AliasDuplicadoException(alias);
        }
        return alias;
    }

    /** Regra 2: gera um código base62 que ainda não esteja em uso. */
    private String gerarCodigoLivre() {
        for (int tentativa = 0; tentativa < MAX_TENTATIVAS_GERACAO; tentativa++) {
            String codigo = geradorDeCodigo.gerar();
            if (!linkRepository.existsByCodigo(codigo)) {
                return codigo;
            }
        }
        throw new IllegalStateException(
                "Não foi possível gerar um código livre após " + MAX_TENTATIVAS_GERACAO + " tentativas.");
    }
}

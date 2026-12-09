package com.jonatas.shortlinkfactory.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "short_link")
public class ShortLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String codigo;

    @Column(name = "url_original", nullable = false, length = 2048)
    private String urlOriginal;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    /** Opcional. A partir deste instante (inclusive) o link é considerado expirado. */
    @Column(name = "expira_em")
    private Instant expiraEm;

    /** Opcional. Número máximo de redirecionamentos permitidos. */
    @Column(name = "limite_cliques")
    private Integer limiteCliques;

    @Column(name = "total_cliques", nullable = false)
    private long totalCliques;

    /**
     * Lock otimista: rede de segurança contra incrementos perdidos. O redirecionamento já
     * serializa os cliques com trava pessimista ({@code ShortLinkRepository#travarParaAtualizar}).
     */
    @Version
    private Long versao;

    protected ShortLink() {
        // exigido pelo JPA
    }

    public ShortLink(String codigo, String urlOriginal, Instant criadoEm, Instant expiraEm, Integer limiteCliques) {
        this.codigo = codigo;
        this.urlOriginal = urlOriginal;
        this.criadoEm = criadoEm;
        this.expiraEm = expiraEm;
        this.limiteCliques = limiteCliques;
        this.totalCliques = 0;
    }

    /** Regra 4: o link expira quando o instante atual é igual ou posterior a {@code expiraEm}. */
    public boolean estaExpirado(Instant agora) {
        return expiraEm != null && !agora.isBefore(expiraEm);
    }

    /** Regra 5: o limite é atingido quando o total de cliques chega ao limite configurado. */
    public boolean atingiuLimiteDeCliques() {
        return limiteCliques != null && totalCliques >= limiteCliques;
    }

    /** Regra 6: cada redirecionamento bem-sucedido incrementa o contador. */
    public void registrarClique() {
        totalCliques++;
    }

    public Long getId() {
        return id;
    }

    public String getCodigo() {
        return codigo;
    }

    public String getUrlOriginal() {
        return urlOriginal;
    }

    public Instant getCriadoEm() {
        return criadoEm;
    }

    public Instant getExpiraEm() {
        return expiraEm;
    }

    public Integer getLimiteCliques() {
        return limiteCliques;
    }

    public long getTotalCliques() {
        return totalCliques;
    }
}

package com.jonatas.shortlinkfactory.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Registro de um redirecionamento bem-sucedido. */
@Entity
@Table(name = "clique")
public class Clique {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "link_id", nullable = false)
    private ShortLink link;

    @Column(name = "ocorrido_em", nullable = false)
    private Instant ocorridoEm;

    protected Clique() {
        // exigido pelo JPA
    }

    public Clique(ShortLink link, Instant ocorridoEm) {
        this.link = link;
        this.ocorridoEm = ocorridoEm;
    }

    public Long getId() {
        return id;
    }

    public ShortLink getLink() {
        return link;
    }

    public Instant getOcorridoEm() {
        return ocorridoEm;
    }
}

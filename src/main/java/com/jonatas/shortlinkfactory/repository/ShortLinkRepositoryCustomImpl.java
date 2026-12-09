package com.jonatas.shortlinkfactory.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

import com.jonatas.shortlinkfactory.domain.ShortLink;

/** Implementação de {@link ShortLinkRepositoryCustom}, ligada pelo sufixo {@code Impl}. */
class ShortLinkRepositoryCustomImpl implements ShortLinkRepositoryCustom {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public void travarParaAtualizar(ShortLink link) {
        // refresh (e não lock): além de travar, relê total de cliques e versão já commitados
        // por quem segurava a trava antes.
        entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
    }
}

package com.jonatas.shortlinkfactory.repository;

import com.jonatas.shortlinkfactory.domain.ShortLink;

/** Operações do {@link ShortLinkRepository} que o Spring Data não deriva sozinho. */
public interface ShortLinkRepositoryCustom {

    /**
     * Trava a linha do link até o fim da transação ({@code SELECT ... FOR UPDATE}) e recarrega
     * o estado dele do banco. Redirecionamentos simultâneos do mesmo link passam a ser
     * processados um de cada vez, sempre com o contador de cliques atualizado.
     */
    void travarParaAtualizar(ShortLink link);
}

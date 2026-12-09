package com.jonatas.shortlinkfactory.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.jonatas.shortlinkfactory.domain.ShortLink;

public interface ShortLinkRepository extends JpaRepository<ShortLink, Long> {

    Optional<ShortLink> findByCodigo(String codigo);

    boolean existsByCodigo(String codigo);
}

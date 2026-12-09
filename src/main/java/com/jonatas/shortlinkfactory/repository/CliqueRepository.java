package com.jonatas.shortlinkfactory.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.jonatas.shortlinkfactory.domain.Clique;
import com.jonatas.shortlinkfactory.domain.ShortLink;

public interface CliqueRepository extends JpaRepository<Clique, Long> {

    List<Clique> findByLinkOrderByOcorridoEmAsc(ShortLink link);
}

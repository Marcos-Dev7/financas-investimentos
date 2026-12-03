package com.marcosdev7.planejador.repository;

import com.marcosdev7.planejador.domain.MetaFinanceira;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MetaFinanceiraRepository extends JpaRepository<MetaFinanceira, Long> {
    List<MetaFinanceira> findByUsuarioIdOrderByConcluidaAscCriadoEmDesc(Long usuarioId);
    Optional<MetaFinanceira> findByIdAndUsuarioId(Long id, Long usuarioId);
}

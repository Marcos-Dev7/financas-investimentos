package com.marcosdev7.investimentos.repository;

import com.marcosdev7.investimentos.domain.EstrategiaCarteira;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EstrategiaCarteiraRepository extends JpaRepository<EstrategiaCarteira, Long> {
    Optional<EstrategiaCarteira> findByUsuarioId(Long usuarioId);
}

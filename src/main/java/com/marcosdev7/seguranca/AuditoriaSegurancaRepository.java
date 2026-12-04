package com.marcosdev7.seguranca;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditoriaSegurancaRepository extends JpaRepository<AuditoriaSeguranca, Long> {
    List<AuditoriaSeguranca> findTop50ByUsuarioIdOrderByCriadoEmDesc(Long usuarioId);
}

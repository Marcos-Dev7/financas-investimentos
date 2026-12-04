package com.marcosdev7.planejador.repository;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.planejador.domain.OrcamentoCategoria;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrcamentoCategoriaRepository extends JpaRepository<OrcamentoCategoria, Long> {
    List<OrcamentoCategoria> findByUsuarioIdAndMesAndAnoOrderByCategoriaAsc(Long usuarioId, Mes mes, Integer ano);
    List<OrcamentoCategoria> findByUsuarioIdOrderByAnoDescMesAscCategoriaAsc(Long usuarioId);
    Optional<OrcamentoCategoria> findByUsuarioIdAndCategoriaNormalizadaAndMesAndAno(Long usuarioId, String categoriaNormalizada, Mes mes, Integer ano);
    Optional<OrcamentoCategoria> findByIdAndUsuarioId(Long id, Long usuarioId);
}

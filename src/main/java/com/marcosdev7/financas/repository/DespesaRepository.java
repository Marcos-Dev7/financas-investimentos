package com.marcosdev7.financas.repository;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DespesaRepository extends JpaRepository<Despesa, Long> {
    List<Despesa> findByMes(Mes mes);

    Page<Despesa> findByUsuarioId(Long usuarioId, Pageable pageable);

    List<Despesa> findByUsuarioIdOrderByAnoDescMesAscDataVencimentoAsc(Long usuarioId);

    Page<Despesa> findByUsuarioIdAndMes(Long usuarioId, Mes mes, Pageable pageable);

    Page<Despesa> findByUsuarioIdAndAno(Long usuarioId, Integer ano, Pageable pageable);

    Page<Despesa> findByUsuarioIdAndMesAndAno(Long usuarioId, Mes mes, Integer ano, Pageable pageable);

    Optional<Despesa> findByIdAndUsuarioId(Long id, Long usuarioId);

    List<Despesa> findByMesAndUsuarioId(Mes mes, Long usuarioId);

    List<Despesa> findByMesAndAnoAndUsuarioId(Mes mes, Integer ano, Long usuarioId);

    List<Despesa> findByUsuarioIdInOrderByDataVencimentoAsc(Collection<Long> usuarioIds);

    List<Despesa> findByMesAndUsuarioIdIn(Mes mes, Collection<Long> usuarioIds);

    List<Despesa> findByMesAndAnoAndUsuarioIdIn(Mes mes, Integer ano, Collection<Long> usuarioIds);

    @Query("SELECT SUM(d.valor) FROM Despesa d WHERE d.mes = :mes")
    BigDecimal somarTotalPorMes(@Param("mes") Mes mes);

    @Query("SELECT SUM(d.valor) FROM Despesa d WHERE d.mes = :mes AND d.usuario.id = :usuarioId")
    BigDecimal somarTotalPorMesEUsuario(@Param("mes") Mes mes, @Param("usuarioId") Long usuarioId);

    @Query("SELECT SUM(d.valor) FROM Despesa d WHERE d.mes = :mes AND d.ano = :ano AND d.usuario.id = :usuarioId")
    BigDecimal somarTotalPorMesEAnoEUsuario(@Param("mes") Mes mes, @Param("ano") Integer ano, @Param("usuarioId") Long usuarioId);

    List<Despesa> findByIsFixaTrueAndMes(Mes mes);

    List<Despesa> findByIsFixaTrueAndMesAndAno(Mes mes, Integer ano);

    void deleteByUsuarioIdAndGrupoParcelamento(Long usuarioId, String grupoParcelamento);
}

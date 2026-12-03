package com.marcosdev7.planejador.repository;

import com.marcosdev7.planejador.domain.TransacaoImportada;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

public interface TransacaoImportadaRepository extends JpaRepository<TransacaoImportada, Long> {
    boolean existsByUsuarioIdAndOrigemAndExternalTxId(Long usuarioId, String origem, String externalTxId);
    Set<TransacaoImportada> findByUsuarioIdAndOrigemAndExternalTxIdIn(Long usuarioId, String origem, Collection<String> externalTxIds);

    default Set<String> findExistingExternalIds(Long usuarioId, String origem, Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        return findByUsuarioIdAndOrigemAndExternalTxIdIn(usuarioId, origem, ids).stream()
                .map(TransacaoImportada::getExternalTxId)
                .collect(Collectors.toSet());
    }
}

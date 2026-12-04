package com.marcosdev7.mensageria.repository;

import com.marcosdev7.mensageria.domain.MensageriaVinculo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MensageriaVinculoRepository extends JpaRepository<MensageriaVinculo, Long> {
    Optional<MensageriaVinculo> findByUsuarioId(Long usuarioId);
    Optional<MensageriaVinculo> findByCodigoVinculacao(String codigoVinculacao);
    Optional<MensageriaVinculo> findByCanalAndChatIdAndAtivoTrue(String canal, String chatId);
    List<MensageriaVinculo> findAllByCanalAndChatIdAndAtivoTrue(String canal, String chatId);
    List<MensageriaVinculo> findByAtivoTrueAndNotificarVencimentosTrue();
}

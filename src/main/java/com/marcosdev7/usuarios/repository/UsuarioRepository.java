package com.marcosdev7.usuarios.repository;

import com.marcosdev7.usuarios.domain.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {
    Optional<Usuario> findByEmail(String email);
    Optional<Usuario> findByEmailIgnoreCase(String email);
    Optional<Usuario> findByEmailPendenteIgnoreCase(String emailPendente);
    Optional<Usuario> findByEmailRecuperacaoIgnoreCase(String emailRecuperacao);
    Optional<Usuario> findByTelefone(String telefone);
    Optional<Usuario> findByTokenRecuperacao(String tokenRecuperacao);
    Optional<Usuario> findByDesafio2FaToken(String desafio2FaToken);
    boolean existsByEmail(String email);
    boolean existsByEmailIgnoreCaseOrEmailPendenteIgnoreCase(String email, String emailPendente);
    long deleteByEmailVerificadoFalseAndCriadoEmBefore(LocalDateTime limite);
}

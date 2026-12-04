package com.marcosdev7.seguranca;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "auditoria_seguranca")
public class AuditoriaSeguranca {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "usuario_id")
    private Long usuarioId;

    @Column(name = "email_mascarado", length = 120)
    private String emailMascarado;

    @Column(nullable = false, length = 60)
    private String evento;

    @Column(length = 255)
    private String detalhes;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    public AuditoriaSeguranca(Long usuarioId, String emailMascarado, String evento, String detalhes) {
        this.usuarioId = usuarioId;
        this.emailMascarado = emailMascarado;
        this.evento = evento;
        this.detalhes = detalhes;
        this.criadoEm = LocalDateTime.now();
    }
}

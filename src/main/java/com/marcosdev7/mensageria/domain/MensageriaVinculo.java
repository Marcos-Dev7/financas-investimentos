package com.marcosdev7.mensageria.domain;

import com.marcosdev7.usuarios.domain.Usuario;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "mensageria_vinculo")
public class MensageriaVinculo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false, unique = true)
    private Usuario usuario;

    @Column(nullable = false, length = 20)
    private String canal = "TELEGRAM";

    @Column(name = "chat_id", length = 80)
    private String chatId;

    @Column(length = 30)
    private String telefone;

    @Column(name = "codigo_vinculacao", length = 16)
    private String codigoVinculacao;

    @Column(name = "codigo_expiracao")
    private LocalDateTime codigoExpiracao;

    @Column(nullable = false)
    private Boolean ativo = false;

    @Column(name = "notificar_vencimentos", nullable = false)
    private Boolean notificarVencimentos = true;

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm = LocalDateTime.now();

    public MensageriaVinculo(Usuario usuario) {
        this.usuario = usuario;
    }

    public void prepararCodigoVinculacao(String codigo) {
        prepararCodigoVinculacao(codigo, LocalDateTime.now().plusMinutes(15));
    }

    public void prepararCodigoVinculacao(String codigo, LocalDateTime expiracao) {
        this.codigoVinculacao = codigo;
        this.codigoExpiracao = expiracao;
        this.atualizadoEm = LocalDateTime.now();
    }

    public boolean codigoVinculacaoExpirado() {
        return this.codigoExpiracao != null && LocalDateTime.now().isAfter(this.codigoExpiracao);
    }

    public void vincularChat(String canal, String chatId) {
        this.canal = canal != null ? canal : "TELEGRAM";
        this.chatId = chatId;
        this.ativo = true;
        this.codigoVinculacao = null;
        this.codigoExpiracao = null;
        this.atualizadoEm = LocalDateTime.now();
    }

    public void alterarNotificacoes(boolean notificar) {
        this.notificarVencimentos = notificar;
        this.atualizadoEm = LocalDateTime.now();
    }

    public void desvincular() {
        this.chatId = null;
        this.codigoVinculacao = null;
        this.codigoExpiracao = null;
        this.ativo = false;
        this.atualizadoEm = LocalDateTime.now();
    }
}

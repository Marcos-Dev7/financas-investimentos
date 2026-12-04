package com.marcosdev7.planejador.domain;

import com.marcosdev7.usuarios.domain.Usuario;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "meta_financeira")
public class MetaFinanceira {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false, length = 80)
    private String titulo;

    @Column(name = "valor_alvo", nullable = false, precision = 14, scale = 2)
    private BigDecimal valorAlvo;

    @Column(name = "valor_atual", nullable = false, precision = 14, scale = 2)
    private BigDecimal valorAtual = BigDecimal.ZERO;

    @Column(name = "aporte_mensal_desejado", nullable = false, precision = 14, scale = 2)
    private BigDecimal aporteMensalDesejado = BigDecimal.ZERO;

    @Column(nullable = false)
    private Boolean concluida = false;

    @Column(name = "vincular_reserva_cdb", nullable = false)
    private Boolean vincularReservaCdb = false;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    public MetaFinanceira(Usuario usuario, String titulo, BigDecimal valorAlvo, BigDecimal valorAtual, BigDecimal aporteMensalDesejado) {
        this(usuario, titulo, valorAlvo, valorAtual, aporteMensalDesejado, false);
    }

    public MetaFinanceira(Usuario usuario, String titulo, BigDecimal valorAlvo, BigDecimal valorAtual, BigDecimal aporteMensalDesejado, Boolean vincularReservaCdb) {
        this.usuario = usuario;
        this.titulo = titulo.trim();
        this.valorAlvo = valorAlvo;
        this.valorAtual = valorAtual != null ? valorAtual : BigDecimal.ZERO;
        this.aporteMensalDesejado = aporteMensalDesejado != null ? aporteMensalDesejado : BigDecimal.ZERO;
        this.vincularReservaCdb = Boolean.TRUE.equals(vincularReservaCdb);
        this.concluida = this.valorAtual.compareTo(this.valorAlvo) >= 0;
    }

    public void registrarAporte(BigDecimal valorAporte) {
        if (valorAporte == null || valorAporte.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("O valor do aporte deve ser maior que zero.");
        }
        this.valorAtual = this.valorAtual.add(valorAporte);
        if (this.valorAtual.compareTo(this.valorAlvo) >= 0) {
            this.concluida = true;
        }
    }

    public void atualizarMeta(String titulo, BigDecimal valorAlvo, BigDecimal valorAtual, BigDecimal aporteMensalDesejado, Boolean vincularReservaCdb) {
        if (titulo != null && !titulo.isBlank()) {
            this.titulo = titulo.trim();
        }
        if (valorAlvo != null) {
            this.valorAlvo = valorAlvo;
        }
        if (valorAtual != null) {
            this.valorAtual = valorAtual;
        }
        if (aporteMensalDesejado != null) {
            this.aporteMensalDesejado = aporteMensalDesejado;
        }
        if (vincularReservaCdb != null) {
            this.vincularReservaCdb = vincularReservaCdb;
        }
        this.concluida = this.valorAtual.compareTo(this.valorAlvo) >= 0;
    }
}

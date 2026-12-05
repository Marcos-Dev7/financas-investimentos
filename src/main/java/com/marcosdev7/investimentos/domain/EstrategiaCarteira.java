package com.marcosdev7.investimentos.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "estrategia_carteira")
public class EstrategiaCarteira {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "usuario_id", nullable = false, unique = true)
    private Long usuarioId;

    @Enumerated(EnumType.STRING)
    @Column(name = "perfil_risco", nullable = false, length = 20)
    private PerfilRiscoInvestimento perfilRisco = PerfilRiscoInvestimento.MODERADO;

    @Column(name = "meses_reserva", nullable = false)
    private Integer mesesReserva = 6;

    @Column(name = "pct_liquidez", nullable = false)
    private Integer pctLiquidez = 40;

    @Column(name = "pct_tesouro", nullable = false)
    private Integer pctTesouro = 25;

    @Column(name = "pct_fiis", nullable = false)
    private Integer pctFiis = 20;

    @Column(name = "pct_acoes", nullable = false)
    private Integer pctAcoes = 15;

    @Column(name = "tickers_monitorados", nullable = false, length = 300)
    private String tickersMonitorados = "BBAS3,TAEE11,BBSE3,MXRF11,HGLG11,IVVB11";

    @Column(name = "atualizado_em", nullable = false)
    private LocalDateTime atualizadoEm = LocalDateTime.now();

    public EstrategiaCarteira(Long usuarioId) {
        this.usuarioId = usuarioId;
    }

    public void atualizar(
            PerfilRiscoInvestimento perfilRisco,
            Integer mesesReserva,
            Integer pctLiquidez,
            Integer pctTesouro,
            Integer pctFiis,
            Integer pctAcoes,
            String tickersMonitorados
    ) {
        this.perfilRisco = perfilRisco != null ? perfilRisco : PerfilRiscoInvestimento.MODERADO;
        this.mesesReserva = mesesReserva;
        this.pctLiquidez = pctLiquidez;
        this.pctTesouro = pctTesouro;
        this.pctFiis = pctFiis;
        this.pctAcoes = pctAcoes;
        this.tickersMonitorados = tickersMonitorados;
        this.atualizadoEm = LocalDateTime.now();
    }

    public void aplicarPerfil(PerfilRiscoInvestimento perfil, String tickersCustomizados) {
        PerfilRiscoInvestimento alvo = perfil != null ? perfil : PerfilRiscoInvestimento.MODERADO;
        String tickers = (tickersCustomizados != null && !tickersCustomizados.isBlank())
                ? tickersCustomizados
                : this.tickersMonitorados;
        atualizar(
                alvo,
                alvo.getMesesReservaPadrao(),
                alvo.getPctLiquidez(),
                alvo.getPctTesouro(),
                alvo.getPctFiis(),
                alvo.getPctAcoes(),
                tickers
        );
    }
}

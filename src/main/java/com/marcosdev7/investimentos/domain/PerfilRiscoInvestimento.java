package com.marcosdev7.investimentos.domain;

import lombok.Getter;

import java.math.BigDecimal;

@Getter
public enum PerfilRiscoInvestimento {
    CONSERVADOR(
            "Conservador (Baixo Risco)",
            "Prioriza preservação de capital, liquidez diária e baixa volatilidade (85% a 95% em Renda Fixa).",
            "Proteção de Capital + Escada de Liquidez (80% do aporte na reserva CDB até completar 9 meses)",
            9,
            60,
            30,
            5,
            5,
            new BigDecimal("0.80"),
            new BigDecimal("3.0")
    ),
    MODERADO(
            "Moderado (Equilibrado)",
            "Equilibra segurança em Renda Fixa (65%) com geração de renda passiva em FIIs e Ações (35%).",
            "Core-Satellite + Aportes Constantes (60% do aporte na reserva CDB até completar 6 meses; rebalanceamento sem vendas)",
            6,
            40,
            25,
            20,
            15,
            new BigDecimal("0.60"),
            new BigDecimal("5.0")
    ),
    ARROJADO(
            "Arrojado (Alto Risco)",
            "Foco em multiplicação de patrimônio no longo prazo (65% em Renda Variável) com proteção Barbell em Renda Fixa.",
            "Barbell + Bandas de Rebalanceamento (±5 p.p.) focando ativos descontados abaixo da máxima de 52 semanas",
            4,
            20,
            15,
            25,
            40,
            new BigDecimal("0.40"),
            new BigDecimal("5.0")
    ),
    ARCA(
            "Método ARCA (Primo Rico)",
            "4 pilares equilibrados (25% Caixa CDB, 25% Renda Fixa Tesouro, 25% FIIs, 25% Ações/Exterior) com foco em Liberdade Financeira.",
            "Metodologia ARCA (25/25/25/25) + Preço Teto Barsi (DY >= 6%) e Margem de Segurança Buffett",
            6,
            25,
            25,
            25,
            25,
            new BigDecimal("0.50"),
            new BigDecimal("5.0")
    );

    private final String titulo;
    private final String descricao;
    private final String metodoEstrategia;
    private final int mesesReservaPadrao;
    private final int pctLiquidez;
    private final int pctTesouro;
    private final int pctFiis;
    private final int pctAcoes;
    private final BigDecimal fracaoPrioridadeReserva;
    private final BigDecimal bandaToleranciaPp;

    PerfilRiscoInvestimento(
            String titulo,
            String descricao,
            String metodoEstrategia,
            int mesesReservaPadrao,
            int pctLiquidez,
            int pctTesouro,
            int pctFiis,
            int pctAcoes,
            BigDecimal fracaoPrioridadeReserva,
            BigDecimal bandaToleranciaPp
    ) {
        this.titulo = titulo;
        this.descricao = descricao;
        this.metodoEstrategia = metodoEstrategia;
        this.mesesReservaPadrao = mesesReservaPadrao;
        this.pctLiquidez = pctLiquidez;
        this.pctTesouro = pctTesouro;
        this.pctFiis = pctFiis;
        this.pctAcoes = pctAcoes;
        this.fracaoPrioridadeReserva = fracaoPrioridadeReserva;
        this.bandaToleranciaPp = bandaToleranciaPp;
    }
}

package com.marcosdev7.planejador.dto;

import com.marcosdev7.financas.domain.Mes;

import java.math.BigDecimal;

public record ProjecaoMesResponseDTO(
        Mes mes,
        Integer ano,
        BigDecimal receitasPrevistas,
        BigDecimal despesasLancadas,
        BigDecimal previasFixas,
        BigDecimal totalDespesasPrevistas,
        BigDecimal saldoProjetado,
        String status
) {}

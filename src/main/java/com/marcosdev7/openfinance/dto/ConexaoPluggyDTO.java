package com.marcosdev7.openfinance.dto;

public record ConexaoPluggyDTO(
        String itemId,
        String instituicao,
        String status,
        String executionStatus,
        String ultimoSync,
        int totalContas,
        int totalInvestimentos,
        String detalheErro
) {}

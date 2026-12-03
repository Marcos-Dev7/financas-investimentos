package com.marcosdev7.openfinance.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record InvestimentoPluggyDTO(
        String id,
        String nome,
        String tipo,
        String subtipo,
        String instituicao,
        BigDecimal saldo,
        BigDecimal rendimento,
        BigDecimal taxaAnual,
        LocalDate vencimento
) {}

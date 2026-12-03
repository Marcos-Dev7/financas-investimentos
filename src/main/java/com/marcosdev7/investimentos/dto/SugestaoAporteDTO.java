package com.marcosdev7.investimentos.dto;

import java.math.BigDecimal;

public record SugestaoAporteDTO(
        String classe,
        String titulo,
        String ticker,
        BigDecimal valorSugerido,
        Integer cotasEstimadas,
        String motivo
) {}

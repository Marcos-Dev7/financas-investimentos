package com.marcosdev7.openfinance.dto;

import java.math.BigDecimal;

public record ContaPluggyDTO(
        String id,
        String nome,
        String tipo,
        String subtipo,
        BigDecimal saldo
) {}

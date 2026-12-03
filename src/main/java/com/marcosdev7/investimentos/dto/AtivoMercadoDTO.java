package com.marcosdev7.investimentos.dto;

import java.math.BigDecimal;

public record AtivoMercadoDTO(
        String ticker,
        String classe,
        BigDecimal precoAtual,
        BigDecimal variacao52SemPct,
        BigDecimal dividendYield12m,
        String sinal,
        String observacao
) {}

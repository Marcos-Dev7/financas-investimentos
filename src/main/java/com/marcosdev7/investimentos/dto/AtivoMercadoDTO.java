package com.marcosdev7.investimentos.dto;

import java.math.BigDecimal;

public record AtivoMercadoDTO(
        String ticker,
        String classe,
        BigDecimal precoAtual,
        BigDecimal variacao52SemPct,
        BigDecimal dividendYield12m,
        BigDecimal precoTetoBarsi,
        BigDecimal margemBarsiPct,
        String setorBarsi,
        String recomendacaoCompra,
        String sinal,
        String observacao
) {
    public AtivoMercadoDTO(
            String ticker,
            String classe,
            BigDecimal precoAtual,
            BigDecimal variacao52SemPct,
            BigDecimal dividendYield12m,
            String sinal,
            String observacao
    ) {
        this(ticker, classe, precoAtual, variacao52SemPct, dividendYield12m,
                null, null, null, null, sinal, observacao);
    }
}

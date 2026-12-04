package com.marcosdev7.planejador.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record MetaFinanceiraRequestDTO(
        @NotBlank @Size(min = 2, max = 80)
        String titulo,
        @NotNull @Positive @DecimalMax("999999999.99")
        BigDecimal valorAlvo,
        @DecimalMin("0.00") @DecimalMax("999999999.99")
        BigDecimal valorAtual,
        @DecimalMin("0.00") @DecimalMax("999999999.99")
        BigDecimal aporteMensalDesejado,
        Boolean vincularReservaCdb
) {
    public MetaFinanceiraRequestDTO(
            String titulo,
            BigDecimal valorAlvo,
            BigDecimal valorAtual,
            BigDecimal aporteMensalDesejado
    ) {
        this(titulo, valorAlvo, valorAtual, aporteMensalDesejado, false);
    }
}

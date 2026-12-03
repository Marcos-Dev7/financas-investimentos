package com.marcosdev7.planejador.dto;

import com.marcosdev7.financas.domain.Mes;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record OrcamentoRequestDTO(
        @NotBlank @Size(min = 2, max = 50)
        String categoria,
        @NotNull
        Mes mes,
        @NotNull @Min(2000) @Max(2100)
        Integer ano,
        @NotNull @Positive @DecimalMax("999999999.99")
        BigDecimal limiteValor
) {}

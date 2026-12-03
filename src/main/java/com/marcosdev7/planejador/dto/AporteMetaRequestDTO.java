package com.marcosdev7.planejador.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record AporteMetaRequestDTO(
        @NotNull @Positive @DecimalMax("999999999.99")
        BigDecimal valor
) {}

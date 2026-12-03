package com.marcosdev7.investimentos.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EstrategiaCarteiraRequestDTO(
        @NotNull @Min(1) @Max(24)
        Integer mesesReserva,
        @NotNull @Min(0) @Max(100)
        Integer pctLiquidez,
        @NotNull @Min(0) @Max(100)
        Integer pctTesouro,
        @NotNull @Min(0) @Max(100)
        Integer pctFiis,
        @NotNull @Min(0) @Max(100)
        Integer pctAcoes,
        @Size(max = 300)
        String tickersMonitorados
) {}

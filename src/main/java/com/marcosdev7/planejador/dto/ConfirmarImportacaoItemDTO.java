package com.marcosdev7.planejador.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ConfirmarImportacaoItemDTO(
        @NotBlank @Size(max = 120)
        String externalTxId,
        @NotBlank @Size(min = 2, max = 100)
        String descricao,
        @NotNull @Positive @DecimalMax("999999999.99")
        BigDecimal valor,
        @NotBlank @Pattern(regexp = "DESPESA|RECEITA")
        String tipo,
        @NotNull
        LocalDate data,
        @Size(max = 50)
        String categoria,
        Boolean isFixa
) {}

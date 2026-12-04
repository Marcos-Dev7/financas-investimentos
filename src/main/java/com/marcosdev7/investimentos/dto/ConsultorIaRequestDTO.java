package com.marcosdev7.investimentos.dto;

import jakarta.validation.constraints.Size;

public record ConsultorIaRequestDTO(
        @Size(max = 300)
        String pergunta
) {}

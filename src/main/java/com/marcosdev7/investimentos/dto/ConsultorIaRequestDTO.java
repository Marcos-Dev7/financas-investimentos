package com.marcosdev7.investimentos.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ConsultorIaRequestDTO(
        @Size(max = 300)
        String pergunta,

        @Pattern(regexp = "COMPLETA|BARSI|BUFFETT|ARCA")
        String lente
) {
    public ConsultorIaRequestDTO(String pergunta) {
        this(pergunta, "COMPLETA");
    }
}

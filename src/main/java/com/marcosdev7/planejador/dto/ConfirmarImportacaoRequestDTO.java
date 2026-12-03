package com.marcosdev7.planejador.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ConfirmarImportacaoRequestDTO(
        @NotBlank @Pattern(regexp = "CSV|OFX|PDF|PLUGGY")
        String origem,
        @NotEmpty @Size(max = 500)
        List<@Valid ConfirmarImportacaoItemDTO> itens
) {}

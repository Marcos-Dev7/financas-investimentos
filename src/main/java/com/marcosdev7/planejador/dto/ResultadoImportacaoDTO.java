package com.marcosdev7.planejador.dto;

public record ResultadoImportacaoDTO(
        int importados,
        int duplicadosIgnorados,
        String mensagem
) {}

package com.marcosdev7.investimentos.dto;

public record ConsultorIaResponseDTO(
        boolean habilitado,
        String modelo,
        String analise,
        String avisoPrivacidade,
        String geradoEm
) {}

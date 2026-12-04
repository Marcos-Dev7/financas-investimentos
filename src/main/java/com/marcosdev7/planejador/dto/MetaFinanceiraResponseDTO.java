package com.marcosdev7.planejador.dto;

import java.math.BigDecimal;

public record MetaFinanceiraResponseDTO(
        Long id,
        String titulo,
        BigDecimal valorAlvo,
        BigDecimal valorAtual,
        BigDecimal aporteMensalDesejado,
        BigDecimal percentualConcluido,
        Integer mesesEstimadosRestantes,
        Integer mesesComJurosCompostos,
        boolean vincularReservaCdb,
        boolean concluida
) {}

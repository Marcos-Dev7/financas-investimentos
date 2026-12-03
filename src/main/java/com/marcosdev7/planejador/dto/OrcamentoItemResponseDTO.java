package com.marcosdev7.planejador.dto;

import com.marcosdev7.financas.domain.Mes;

import java.math.BigDecimal;

public record OrcamentoItemResponseDTO(
        Long id,
        String categoria,
        Mes mes,
        Integer ano,
        BigDecimal limiteValor,
        BigDecimal gastoAtual,
        BigDecimal percentualUso,
        String nivelAlerta
) {}

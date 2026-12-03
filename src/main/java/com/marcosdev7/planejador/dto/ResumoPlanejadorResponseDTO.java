package com.marcosdev7.planejador.dto;

import com.marcosdev7.financas.domain.Mes;

import java.math.BigDecimal;
import java.util.List;

public record ResumoPlanejadorResponseDTO(
        Mes mes,
        Integer ano,
        BigDecimal receitaTotal,
        BigDecimal gastosTotaisMes,
        BigDecimal totalOrcado,
        BigDecimal regra50Essenciais,
        BigDecimal regra30Desejos,
        BigDecimal regra20Reserva,
        List<OrcamentoItemResponseDTO> orcamentos
) {}

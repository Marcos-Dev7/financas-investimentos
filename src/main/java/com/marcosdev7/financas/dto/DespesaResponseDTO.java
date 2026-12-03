package com.marcosdev7.financas.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.marcosdev7.financas.domain.Mes;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DespesaResponseDTO(Long id,
                                 String descricao,
                                 BigDecimal valor,
                                 Mes mes,
                                 @JsonFormat(pattern = "dd/MM/yyyy")
                                 LocalDate dataVencimento,
                                 Boolean isFixa,
                                 String categoria,
                                 Boolean isPaga,
                                 Boolean isPrevia,
                                 Mes mesOrigem,
                                 Integer ano,
                                 Integer parcelaAtual,
                                 Integer totalParcelas,
                                 String grupoParcelamento) {

    public DespesaResponseDTO(Long id,
                              String descricao,
                              BigDecimal valor,
                              Mes mes,
                              LocalDate dataVencimento,
                              Boolean isFixa,
                              String categoria,
                              Boolean isPaga) {
        this(id, descricao, valor, mes, dataVencimento, isFixa, categoria, isPaga, false, null, null, null, null, null);
    }

    public DespesaResponseDTO(Long id,
                              String descricao,
                              BigDecimal valor,
                              Mes mes,
                              LocalDate dataVencimento,
                              Boolean isFixa,
                              String categoria,
                              Boolean isPaga,
                              Boolean isPrevia) {
        this(id, descricao, valor, mes, dataVencimento, isFixa, categoria, isPaga, isPrevia, null, null, null, null, null);
    }

    public DespesaResponseDTO(Long id,
                              String descricao,
                              BigDecimal valor,
                              Mes mes,
                              LocalDate dataVencimento,
                              Boolean isFixa,
                              String categoria,
                              Boolean isPaga,
                              Boolean isPrevia,
                              Mes mesOrigem) {
        this(id, descricao, valor, mes, dataVencimento, isFixa, categoria, isPaga, isPrevia, mesOrigem, null, null, null, null);
    }
}

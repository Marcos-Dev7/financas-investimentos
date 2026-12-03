package com.marcosdev7.familia.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.marcosdev7.financas.domain.Mes;

import java.math.BigDecimal;
import java.time.LocalDate;

public record DespesaFamiliaResponseDTO(
        Long id,
        String descricao,
        BigDecimal valor,
        Mes mes,
        @JsonFormat(pattern = "dd/MM/yyyy")
        LocalDate dataVencimento,
        Boolean isFixa,
        String categoria,
        Boolean isPaga,
        String responsavelNome,
        boolean pertenceAoUsuarioLogado,
        boolean isPrevia,
        Mes mesOrigem,
        Integer ano,
        Integer parcelaAtual,
        Integer totalParcelas
) {
    public DespesaFamiliaResponseDTO(
            Long id,
            String descricao,
            BigDecimal valor,
            Mes mes,
            LocalDate dataVencimento,
            Boolean isFixa,
            String categoria,
            Boolean isPaga,
            String responsavelNome,
            boolean pertenceAoUsuarioLogado) {
        this(id, descricao, valor, mes, dataVencimento, isFixa, categoria, isPaga, responsavelNome, pertenceAoUsuarioLogado, false, null, null, null, null);
    }

    public DespesaFamiliaResponseDTO(
            Long id,
            String descricao,
            BigDecimal valor,
            Mes mes,
            LocalDate dataVencimento,
            Boolean isFixa,
            String categoria,
            Boolean isPaga,
            String responsavelNome,
            boolean pertenceAoUsuarioLogado,
            boolean isPrevia) {
        this(id, descricao, valor, mes, dataVencimento, isFixa, categoria, isPaga, responsavelNome, pertenceAoUsuarioLogado, isPrevia, null, null, null, null);
    }

    public DespesaFamiliaResponseDTO(
            Long id,
            String descricao,
            BigDecimal valor,
            Mes mes,
            LocalDate dataVencimento,
            Boolean isFixa,
            String categoria,
            Boolean isPaga,
            String responsavelNome,
            boolean pertenceAoUsuarioLogado,
            boolean isPrevia,
            Mes mesOrigem) {
        this(id, descricao, valor, mes, dataVencimento, isFixa, categoria, isPaga, responsavelNome, pertenceAoUsuarioLogado, isPrevia, mesOrigem, null, null, null);
    }
}

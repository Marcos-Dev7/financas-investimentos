package com.marcosdev7.familia.dto;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Status;

import java.math.BigDecimal;

public record ResumoFamiliaResponseDTO(
        Mes mes,
        BigDecimal receitaTotalFamiliar,
        BigDecimal despesasPagasFamiliares,
        BigDecimal saldoDisponivelFamiliar,
        Status status,
        BigDecimal despesasBrutasFamiliares,
        int totalMembrosAtivos,
        BigDecimal saldoCaixaAtualFamiliar,
        BigDecimal despesasPreviasFixasFamiliares
) {
    public ResumoFamiliaResponseDTO(
            Mes mes,
            BigDecimal receitaTotalFamiliar,
            BigDecimal despesasPagasFamiliares,
            BigDecimal saldoDisponivelFamiliar,
            Status status,
            BigDecimal despesasBrutasFamiliares,
            int totalMembrosAtivos,
            BigDecimal saldoCaixaAtualFamiliar) {
        this(mes, receitaTotalFamiliar, despesasPagasFamiliares, saldoDisponivelFamiliar, status, despesasBrutasFamiliares, totalMembrosAtivos, saldoCaixaAtualFamiliar, BigDecimal.ZERO);
    }

    public ResumoFamiliaResponseDTO(
            Mes mes,
            BigDecimal receitaTotalFamiliar,
            BigDecimal despesasPagasFamiliares,
            BigDecimal saldoDisponivelFamiliar,
            Status status,
            BigDecimal despesasBrutasFamiliares,
            int totalMembrosAtivos) {
        this(mes, receitaTotalFamiliar, despesasPagasFamiliares, saldoDisponivelFamiliar, status, despesasBrutasFamiliares, totalMembrosAtivos, saldoDisponivelFamiliar, BigDecimal.ZERO);
    }
}

package com.marcosdev7.financas.dto;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Status;

import java.math.BigDecimal;

public record SobraMesResponseDTO(Mes mes,
                                  BigDecimal receitaTotal,
                                  BigDecimal despesasPagas,
                                  BigDecimal saldoDisponivel,
                                  Status status,
                                  BigDecimal despesasBrutas,
                                  BigDecimal saldoCaixaAtual,
                                  BigDecimal despesasPreviasFixas) {

    public SobraMesResponseDTO(Mes mes,
                               BigDecimal receitaTotal,
                               BigDecimal despesasPagas,
                               BigDecimal saldoDisponivel,
                               Status status,
                               BigDecimal despesasBrutas,
                               BigDecimal saldoCaixaAtual) {
        this(mes, receitaTotal, despesasPagas, saldoDisponivel, status, despesasBrutas, saldoCaixaAtual, BigDecimal.ZERO);
    }

    public SobraMesResponseDTO(Mes mes,
                               BigDecimal receitaTotal,
                               BigDecimal despesasPagas,
                               BigDecimal saldoDisponivel,
                               Status status,
                               BigDecimal despesasBrutas) {
        this(mes, receitaTotal, despesasPagas, saldoDisponivel, status, despesasBrutas, saldoDisponivel, BigDecimal.ZERO);
    }
}

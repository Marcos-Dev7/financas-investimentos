package com.marcosdev7.openfinance.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ContaPluggyDTO(
        String id,
        String nome,
        String tipo,
        String subtipo,
        BigDecimal saldo,
        String instituicao,
        BigDecimal limiteCredito,
        BigDecimal limiteDisponivel,
        LocalDate vencimentoFatura
) {
    public ContaPluggyDTO(String id, String nome, String tipo, String subtipo, BigDecimal saldo) {
        this(id, nome, tipo, subtipo, saldo, null, null, null, null);
    }
}

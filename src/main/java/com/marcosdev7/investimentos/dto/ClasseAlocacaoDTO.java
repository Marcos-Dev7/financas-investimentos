package com.marcosdev7.investimentos.dto;

import java.math.BigDecimal;

public record ClasseAlocacaoDTO(
        String chave,
        String nome,
        BigDecimal saldoAtual,
        BigDecimal pctAtual,
        Integer pctAlvo,
        BigDecimal desvioPct
) {}

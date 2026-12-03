package com.marcosdev7.financas.dto;

import com.marcosdev7.financas.domain.Mes;

import java.math.BigDecimal;

public record SaldoResponseDTO (Long id,
                                String descricao,
                                BigDecimal valor,
                                Mes mes,
                                Integer ano,
                                Boolean isFixa,
                                Boolean isRecebida,
                                Integer parcelaAtual,
                                Integer totalParcelas,
                                String grupoParcelamento){
    public SaldoResponseDTO(Long id, String descricao, BigDecimal valor, Mes mes, Integer ano) {
        this(id, descricao, valor, mes, ano, false, true, null, null, null);
    }
}

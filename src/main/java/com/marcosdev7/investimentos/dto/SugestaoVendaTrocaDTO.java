package com.marcosdev7.investimentos.dto;

import java.math.BigDecimal;

public record SugestaoVendaTrocaDTO(
        String ativoOrigem,
        String classeOrigem,
        BigDecimal saldoAtual,
        String acao,
        String nivel,
        int scoreVenda,
        String rotuloMetrica,
        String ativoDestinoSugerido,
        BigDecimal valorSugeridoTroca,
        String alertaImposto,
        String explicacao
) {}

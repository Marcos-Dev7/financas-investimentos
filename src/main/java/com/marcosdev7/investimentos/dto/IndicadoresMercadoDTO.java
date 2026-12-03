package com.marcosdev7.investimentos.dto;

import java.math.BigDecimal;

public record IndicadoresMercadoDTO(
        BigDecimal selicMetaAnual,
        BigDecimal cdiAnual,
        BigDecimal ipcaMensal,
        String atualizadoEm
) {}

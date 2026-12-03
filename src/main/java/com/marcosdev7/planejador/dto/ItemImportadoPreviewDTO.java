package com.marcosdev7.planejador.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ItemImportadoPreviewDTO(
        String externalTxId,
        String origem,
        String descricao,
        BigDecimal valor,
        String tipo,
        LocalDate data,
        String categoriaSugerida,
        boolean jaImportado,
        boolean transferenciaInterna,
        Long despesaConciliavelId,
        String despesaConciliavelDesc
) {
    public ItemImportadoPreviewDTO(
            String externalTxId,
            String origem,
            String descricao,
            BigDecimal valor,
            String tipo,
            LocalDate data,
            String categoriaSugerida,
            boolean jaImportado
    ) {
        this(externalTxId, origem, descricao, valor, tipo, data, categoriaSugerida, jaImportado, false, null, null);
    }
}

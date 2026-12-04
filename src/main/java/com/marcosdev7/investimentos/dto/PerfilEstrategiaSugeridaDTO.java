package com.marcosdev7.investimentos.dto;

import com.marcosdev7.investimentos.domain.PerfilRiscoInvestimento;

public record PerfilEstrategiaSugeridaDTO(
        PerfilRiscoInvestimento codigo,
        String titulo,
        String descricao,
        String metodoEstrategia,
        int mesesReserva,
        int pctLiquidez,
        int pctTesouro,
        int pctFiis,
        int pctAcoes
) {
    public static PerfilEstrategiaSugeridaDTO de(PerfilRiscoInvestimento perfil) {
        return new PerfilEstrategiaSugeridaDTO(
                perfil,
                perfil.getTitulo(),
                perfil.getDescricao(),
                perfil.getMetodoEstrategia(),
                perfil.getMesesReservaPadrao(),
                perfil.getPctLiquidez(),
                perfil.getPctTesouro(),
                perfil.getPctFiis(),
                perfil.getPctAcoes()
        );
    }
}

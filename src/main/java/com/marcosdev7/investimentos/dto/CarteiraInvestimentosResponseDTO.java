package com.marcosdev7.investimentos.dto;

import com.marcosdev7.investimentos.domain.PerfilRiscoInvestimento;

import java.math.BigDecimal;
import java.util.List;

public record CarteiraInvestimentosResponseDTO(
        PerfilRiscoInvestimento perfilRisco,
        String metodoEstrategia,
        Integer mesesReserva,
        Integer pctLiquidez,
        Integer pctTesouro,
        Integer pctFiis,
        Integer pctAcoes,
        String tickersMonitorados,
        BigDecimal gastoFixoMensal,
        BigDecimal reservaIdealCdb,
        BigDecimal reservaAtualCdb,
        BigDecimal faltaReservaCdb,
        BigDecimal pctReservaCdb,
        BigDecimal saldoTotalCarteira,
        BigDecimal saldoEmContasBancarias,
        BigDecimal aporteConsiderado,
        BigDecimal rendaPassivaMensalEstimada,
        BigDecimal rendaPassivaAnualEstimada,
        BigDecimal coberturaDespesasFixasPct,
        BigDecimal patrimonioLiberdadeFinanceira,
        Integer mesesParaLiberdadeFinanceira,
        IndicadoresMercadoDTO indicadores,
        List<ClasseAlocacaoDTO> classes,
        List<AtivoMercadoDTO> radarMercado,
        List<SugestaoAporteDTO> planoAporteMensal,
        List<String> alertas,
        List<OportunidadeMercadoDTO> oportunidades,
        List<SugestaoVendaTrocaDTO> sugestoesVendaTroca,
        List<PerfilEstrategiaSugeridaDTO> perfisDisponiveis
) {
    public CarteiraInvestimentosResponseDTO(
            PerfilRiscoInvestimento perfilRisco,
            String metodoEstrategia,
            Integer mesesReserva,
            Integer pctLiquidez,
            Integer pctTesouro,
            Integer pctFiis,
            Integer pctAcoes,
            String tickersMonitorados,
            BigDecimal gastoFixoMensal,
            BigDecimal reservaIdealCdb,
            BigDecimal reservaAtualCdb,
            BigDecimal faltaReservaCdb,
            BigDecimal pctReservaCdb,
            BigDecimal saldoTotalCarteira,
            BigDecimal saldoEmContasBancarias,
            BigDecimal aporteConsiderado,
            BigDecimal rendaPassivaMensalEstimada,
            BigDecimal rendaPassivaAnualEstimada,
            BigDecimal coberturaDespesasFixasPct,
            BigDecimal patrimonioLiberdadeFinanceira,
            Integer mesesParaLiberdadeFinanceira,
            IndicadoresMercadoDTO indicadores,
            List<ClasseAlocacaoDTO> classes,
            List<AtivoMercadoDTO> radarMercado,
            List<SugestaoAporteDTO> planoAporteMensal,
            List<String> alertas,
            List<OportunidadeMercadoDTO> oportunidades,
            List<PerfilEstrategiaSugeridaDTO> perfisDisponiveis
    ) {
        this(perfilRisco, metodoEstrategia, mesesReserva, pctLiquidez, pctTesouro, pctFiis, pctAcoes,
                tickersMonitorados, gastoFixoMensal, reservaIdealCdb, reservaAtualCdb, faltaReservaCdb,
                pctReservaCdb, saldoTotalCarteira, saldoEmContasBancarias, aporteConsiderado,
                rendaPassivaMensalEstimada, rendaPassivaAnualEstimada, coberturaDespesasFixasPct,
                patrimonioLiberdadeFinanceira, mesesParaLiberdadeFinanceira, indicadores, classes,
                radarMercado, planoAporteMensal, alertas, oportunidades, List.of(), perfisDisponiveis);
    }

    public CarteiraInvestimentosResponseDTO(
            PerfilRiscoInvestimento perfilRisco,
            String metodoEstrategia,
            Integer mesesReserva,
            Integer pctLiquidez,
            Integer pctTesouro,
            Integer pctFiis,
            Integer pctAcoes,
            String tickersMonitorados,
            BigDecimal gastoFixoMensal,
            BigDecimal reservaIdealCdb,
            BigDecimal reservaAtualCdb,
            BigDecimal faltaReservaCdb,
            BigDecimal pctReservaCdb,
            BigDecimal saldoTotalCarteira,
            BigDecimal saldoEmContasBancarias,
            BigDecimal aporteConsiderado,
            BigDecimal rendaPassivaMensalEstimada,
            BigDecimal rendaPassivaAnualEstimada,
            BigDecimal coberturaDespesasFixasPct,
            IndicadoresMercadoDTO indicadores,
            List<ClasseAlocacaoDTO> classes,
            List<AtivoMercadoDTO> radarMercado,
            List<SugestaoAporteDTO> planoAporteMensal,
            List<String> alertas,
            List<OportunidadeMercadoDTO> oportunidades,
            List<PerfilEstrategiaSugeridaDTO> perfisDisponiveis
    ) {
        this(perfilRisco, metodoEstrategia, mesesReserva, pctLiquidez, pctTesouro, pctFiis, pctAcoes,
                tickersMonitorados, gastoFixoMensal, reservaIdealCdb, reservaAtualCdb, faltaReservaCdb,
                pctReservaCdb, saldoTotalCarteira, saldoEmContasBancarias, aporteConsiderado,
                rendaPassivaMensalEstimada, rendaPassivaAnualEstimada, coberturaDespesasFixasPct,
                null, null, indicadores, classes, radarMercado, planoAporteMensal, alertas,
                oportunidades, List.of(), perfisDisponiveis);
    }
}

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
        IndicadoresMercadoDTO indicadores,
        List<ClasseAlocacaoDTO> classes,
        List<AtivoMercadoDTO> radarMercado,
        List<SugestaoAporteDTO> planoAporteMensal,
        List<String> alertas,
        List<OportunidadeMercadoDTO> oportunidades,
        List<PerfilEstrategiaSugeridaDTO> perfisDisponiveis
) {}

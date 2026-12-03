package com.marcosdev7.openfinance.dto;

import java.math.BigDecimal;
import java.util.List;

public record OpenFinanceVisaoDTO(
        List<ConexaoPluggyDTO> conexoes,
        List<ContaPluggyDTO> contas,
        List<InvestimentoPluggyDTO> investimentos,
        BigDecimal totalSaldoContas,
        BigDecimal totalFaturaCartoes,
        BigDecimal totalLimiteDisponivel,
        BigDecimal totalInvestido,
        List<PluggyWebhookEventoDTO> ultimosWebhooks
) {
    public OpenFinanceVisaoDTO(
            List<ConexaoPluggyDTO> conexoes,
            List<ContaPluggyDTO> contas,
            List<InvestimentoPluggyDTO> investimentos,
            BigDecimal totalSaldoContas,
            BigDecimal totalFaturaCartoes,
            BigDecimal totalLimiteDisponivel,
            BigDecimal totalInvestido
    ) {
        this(conexoes, contas, investimentos, totalSaldoContas, totalFaturaCartoes, totalLimiteDisponivel, totalInvestido, List.of());
    }
}

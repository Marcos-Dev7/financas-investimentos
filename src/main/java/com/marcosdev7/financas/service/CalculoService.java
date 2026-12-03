package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Status;
import com.marcosdev7.financas.dto.SobraMesResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CalculoService {

    private final SaldoService saldoService;
    private final DespesaService despesaService;

    public SobraMesResponseDTO calculaSobraLivreMes(Mes mes) {
        return calculaSobraLivreMes(mes, null);
    }

    public SobraMesResponseDTO calculaSobraLivreMes(Mes mes, Integer ano) {
        var receitaLancada = ano == null
                ? saldoService.somarTotalEntradas(mes)
                : saldoService.somarTotalEntradas(mes, ano);
        var receitasPreviasFixas = Optional.ofNullable(
                ano == null ? BigDecimal.ZERO : saldoService.somarPreviaReceitasFixasMes(mes, ano)
        ).orElse(BigDecimal.ZERO);
        var receitaTotal = receitaLancada.add(receitasPreviasFixas);
        var receitaRecebida = Optional.ofNullable(
                saldoService.somarEntradasRecebidas(mes, ano)
        ).orElse(receitaLancada);
        var despesasPagas = ano == null
                ? despesaService.somarSaidaMes(mes)
                : despesaService.somarSaidaMes(mes, ano);
        var despesasBrutasLancadas = Optional.ofNullable(
                ano == null ? despesaService.somarTotalBruto(mes) : despesaService.somarTotalBruto(mes, ano)
        ).orElse(BigDecimal.ZERO);
        var despesasPreviasFixas = Optional.ofNullable(
                ano == null ? despesaService.somarPreviasFixasMes(mes) : despesaService.somarPreviasFixasMes(mes, ano)
        ).orElse(BigDecimal.ZERO);
        var bruto = despesasBrutasLancadas.add(despesasPreviasFixas);

        var saldoCaixaAtual = receitaRecebida.subtract(despesasPagas);
        var saldoPrevisto = receitaTotal.subtract(bruto);
        Status status;

        if (saldoPrevisto.compareTo(BigDecimal.ZERO) < 0) {
            status = Status.DEFICIT;
        } else if (saldoPrevisto.compareTo(BigDecimal.ZERO) == 0) {
            status = Status.LIMITE;
        } else {
            status = Status.POSITIVO;
        }

        return new SobraMesResponseDTO(mes, receitaTotal, despesasPagas, saldoPrevisto, status, bruto, saldoCaixaAtual, despesasPreviasFixas);
    }
}

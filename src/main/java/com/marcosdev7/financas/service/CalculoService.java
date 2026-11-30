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
        var receitaTotal = saldoService.somarTotalEntradas(mes);
        var despesasPagas = despesaService.somarSaidaMes(mes);
        var despesasBrutasLancadas = Optional.ofNullable(despesaService.somarTotalBruto(mes)).orElse(BigDecimal.ZERO);
        var despesasPreviasFixas = Optional.ofNullable(despesaService.somarPreviasFixasMes(mes)).orElse(BigDecimal.ZERO);
        var bruto = despesasBrutasLancadas.add(despesasPreviasFixas);

        var saldoCaixaAtual = receitaTotal.subtract(despesasPagas);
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

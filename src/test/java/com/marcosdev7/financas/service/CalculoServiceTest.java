package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Status;
import com.marcosdev7.financas.dto.SobraMesResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CalculoServiceTest {

    @Mock
    private SaldoService saldoService;

    @Mock
    private DespesaService despesaService;

    @InjectMocks
    private CalculoService calculoService;

    @Test
    @DisplayName("Deve retornar Status POSITIVO quando a receita superar as despesas brutas previstas")
    void deveRetornarStatusPositivoQuandoSobraPositiva() {
        when(saldoService.somarTotalEntradas(Mes.MAIO)).thenReturn(new BigDecimal("6000.00"));
        when(despesaService.somarSaidaMes(Mes.MAIO)).thenReturn(new BigDecimal("3500.00"));
        when(despesaService.somarTotalBruto(Mes.MAIO)).thenReturn(new BigDecimal("4200.00"));

        SobraMesResponseDTO resultado = calculoService.calculaSobraLivreMes(Mes.MAIO);

        assertThat(resultado.mes()).isEqualTo(Mes.MAIO);
        assertThat(resultado.receitaTotal()).isEqualByComparingTo("6000.00");
        assertThat(resultado.despesasPagas()).isEqualByComparingTo("3500.00");
        assertThat(resultado.saldoDisponivel()).isEqualByComparingTo("1800.00");
        assertThat(resultado.saldoCaixaAtual()).isEqualByComparingTo("2500.00");
        assertThat(resultado.status()).isEqualTo(Status.POSITIVO);
        assertThat(resultado.despesasBrutas()).isEqualByComparingTo("4200.00");
    }

    @Test
    @DisplayName("Deve retornar Status LIMITE quando o saldo previsto for exatamente zero")
    void deveRetornarStatusLimiteQuandoSaldoZero() {
        when(saldoService.somarTotalEntradas(Mes.JUNHO)).thenReturn(new BigDecimal("4500.00"));
        when(despesaService.somarSaidaMes(Mes.JUNHO)).thenReturn(new BigDecimal("4000.00"));
        when(despesaService.somarTotalBruto(Mes.JUNHO)).thenReturn(new BigDecimal("4500.00"));

        SobraMesResponseDTO resultado = calculoService.calculaSobraLivreMes(Mes.JUNHO);

        assertThat(resultado.saldoDisponivel()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(resultado.saldoCaixaAtual()).isEqualByComparingTo("500.00");
        assertThat(resultado.status()).isEqualTo(Status.LIMITE);
    }

    @Test
    @DisplayName("Deve retornar Status DEFICIT imediatamente quando as despesas previstas superarem a receita mesmo antes de pagar")
    void deveRetornarStatusDeficitQuandoDespesasPrevistasSuperaremReceita() {
        when(saldoService.somarTotalEntradas(Mes.DEZEMBRO)).thenReturn(new BigDecimal("4699.00"));
        when(despesaService.somarSaidaMes(Mes.DEZEMBRO)).thenReturn(BigDecimal.ZERO);
        when(despesaService.somarTotalBruto(Mes.DEZEMBRO)).thenReturn(new BigDecimal("5444.86"));

        SobraMesResponseDTO resultado = calculoService.calculaSobraLivreMes(Mes.DEZEMBRO);

        assertThat(resultado.saldoDisponivel()).isEqualByComparingTo("-745.86");
        assertThat(resultado.saldoCaixaAtual()).isEqualByComparingTo("4699.00");
        assertThat(resultado.status()).isEqualTo(Status.DEFICIT);
    }

    @Test
    @DisplayName("Deve somar prévia de despesas fixas nas despesas brutas previstas e descontar da sobra livre")
    void deveSomarPreviasFixasNaSobraLivrePrevista() {
        when(saldoService.somarTotalEntradas(Mes.DEZEMBRO)).thenReturn(new BigDecimal("5000.00"));
        when(despesaService.somarSaidaMes(Mes.DEZEMBRO)).thenReturn(BigDecimal.ZERO);
        when(despesaService.somarTotalBruto(Mes.DEZEMBRO)).thenReturn(new BigDecimal("1000.00"));
        when(despesaService.somarPreviasFixasMes(Mes.DEZEMBRO)).thenReturn(new BigDecimal("2200.00"));

        SobraMesResponseDTO resultado = calculoService.calculaSobraLivreMes(Mes.DEZEMBRO);

        assertThat(resultado.despesasBrutas()).isEqualByComparingTo("3200.00");
        assertThat(resultado.despesasPreviasFixas()).isEqualByComparingTo("2200.00");
        assertThat(resultado.saldoDisponivel()).isEqualByComparingTo("1800.00");
        assertThat(resultado.saldoCaixaAtual()).isEqualByComparingTo("5000.00");
        assertThat(resultado.status()).isEqualTo(Status.POSITIVO);
    }
}

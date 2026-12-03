package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.repository.DespesaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AgendadorServiceTest {

    @Mock
    private DespesaRepository despesaRepository;

    @InjectMocks
    private AgendadorService agendadorService;

    @Test
    @DisplayName("Deve projetar despesas fixas do mês anterior para o mês atual com ano correto, isPaga false e data +1 mês")
    void deveProjetarDespesasFixasParaMesSeguinte() {
        YearMonth atual = YearMonth.now();
        YearMonth anterior = atual.minusMonths(1);
        Mes mesAtual = Mes.values()[atual.getMonthValue() - 1];
        Mes mesAnterior = Mes.values()[anterior.getMonthValue() - 1];
        LocalDate vencimentoAnterior = LocalDate.of(anterior.getYear(), anterior.getMonthValue(), 15);

        Despesa despesaFixa = new Despesa(
                1L,
                "Aluguel",
                mesAnterior,
                vencimentoAnterior,
                true,
                true,
                new BigDecimal("1800.00"),
                "Moradia"
        );

        when(despesaRepository.findByIsFixaTrueAndMesAndAno(mesAnterior, anterior.getYear()))
                .thenReturn(List.of(despesaFixa));

        agendadorService.projetarDespesasMesSeguinte();

        ArgumentCaptor<Despesa> captor = ArgumentCaptor.forClass(Despesa.class);
        verify(despesaRepository).save(captor.capture());

        Despesa projetada = captor.getValue();
        assertThat(projetada.getDescricao()).isEqualTo("Aluguel");
        assertThat(projetada.getMes()).isEqualTo(mesAtual);
        assertThat(projetada.getAno()).isEqualTo(atual.getYear());
        assertThat(projetada.getValor()).isEqualByComparingTo("1800.00");
        assertThat(projetada.getIsFixa()).isTrue();
        assertThat(projetada.getIsPaga()).isFalse();
        assertThat(projetada.getDataVencimento()).isEqualTo(vencimentoAnterior.plusMonths(1));
        assertThat(projetada.getCategoria()).isEqualTo("Moradia");
    }

    @Test
    @DisplayName("Deve projetar corretamente na virada de Dezembro para Janeiro do ano seguinte")
    void deveProjetarNaViradaDeAno() {
        AgendadorService viradaJan = new AgendadorService(despesaRepository) {
            @Override
            protected YearMonth obterMesAnoAtual() {
                return YearMonth.of(2027, 1);
            }
        };

        Despesa fixaDezembro = new Despesa(
                10L, "Internet", Mes.DEZEMBRO, LocalDate.of(2026, 12, 10),
                true, true, new BigDecimal("120.00"), "Moradia"
        );

        when(despesaRepository.findByIsFixaTrueAndMesAndAno(Mes.DEZEMBRO, 2026))
                .thenReturn(List.of(fixaDezembro));

        viradaJan.projetarDespesasMesSeguinte();

        ArgumentCaptor<Despesa> captor = ArgumentCaptor.forClass(Despesa.class);
        verify(despesaRepository).save(captor.capture());
        assertThat(captor.getValue().getMes()).isEqualTo(Mes.JANEIRO);
        assertThat(captor.getValue().getAno()).isEqualTo(2027);
        assertThat(captor.getValue().getDataVencimento()).isEqualTo(LocalDate.of(2027, 1, 10));
    }

    @Test
    @DisplayName("Não deve salvar nenhuma despesa quando não houver despesas fixas no mês anterior")
    void naoDeveSalvarQuandoNaoHouverDespesasFixas() {
        YearMonth anterior = YearMonth.now().minusMonths(1);
        Mes mesAnterior = Mes.values()[anterior.getMonthValue() - 1];
        when(despesaRepository.findByIsFixaTrueAndMesAndAno(mesAnterior, anterior.getYear()))
                .thenReturn(List.of());

        agendadorService.projetarDespesasMesSeguinte();

        verify(despesaRepository, never()).save(any());
    }
}

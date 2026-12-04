package com.marcosdev7.planejador.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.financas.service.DespesaService;
import com.marcosdev7.financas.service.SaldoService;
import com.marcosdev7.planejador.domain.MetaFinanceira;
import com.marcosdev7.planejador.domain.OrcamentoCategoria;
import com.marcosdev7.planejador.dto.*;
import com.marcosdev7.planejador.repository.MetaFinanceiraRepository;
import com.marcosdev7.planejador.repository.OrcamentoCategoriaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlanejadorServiceTest {

    @Mock
    private OrcamentoCategoriaRepository orcamentoRepository;
    @Mock
    private MetaFinanceiraRepository metaRepository;
    @Mock
    private DespesaRepository despesaRepository;
    @Mock
    private SaldoRepository saldoRepository;
    @Mock
    private DespesaService despesaService;
    @Mock
    private SaldoService saldoService;

    @InjectMocks
    private PlanejadorService planejadorService;

    private final Usuario usuario = new Usuario(1L, "Marcos", "marcos@email.com", "hash");

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuario, null, usuario.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Deve calcular regra 50/30/20 e níveis de alerta dos orçamentos por categoria")
    void deveCalcularResumoOrcamentoERegra503020() {
        Saldo salario = new Saldo("Salário", new BigDecimal("10000.00"), Mes.DEZEMBRO, 2026);
        Despesa mercado = new Despesa("Mercado", Mes.DEZEMBRO, 2026, new BigDecimal("850.00"), false, LocalDate.of(2026, 12, 5), "Alimentação");
        Despesa lazer = new Despesa("Show", Mes.DEZEMBRO, 2026, new BigDecimal("600.00"), false, LocalDate.of(2026, 12, 8), "Lazer");

        OrcamentoCategoria orcAlim = new OrcamentoCategoria(usuario, "Alimentação", Mes.DEZEMBRO, 2026, new BigDecimal("1000.00"));
        OrcamentoCategoria orcLazer = new OrcamentoCategoria(usuario, "Lazer", Mes.DEZEMBRO, 2026, new BigDecimal("500.00"));

        when(saldoRepository.findByMesAndAnoAndUsuarioId(Mes.DEZEMBRO, 2026, 1L)).thenReturn(List.of(salario));
        when(despesaRepository.findByMesAndAnoAndUsuarioId(Mes.DEZEMBRO, 2026, 1L)).thenReturn(List.of(mercado, lazer));
        when(despesaService.listarPreviasMes(Mes.DEZEMBRO, 2026)).thenReturn(List.of());
        when(orcamentoRepository.findByUsuarioIdAndMesAndAnoOrderByCategoriaAsc(1L, Mes.DEZEMBRO, 2026))
                .thenReturn(List.of(orcAlim, orcLazer));

        ResumoPlanejadorResponseDTO resumo = planejadorService.obterResumo(Mes.DEZEMBRO, 2026);

        assertThat(resumo.regra50Essenciais()).isEqualByComparingTo("5000.00");
        assertThat(resumo.regra30Desejos()).isEqualByComparingTo("3000.00");
        assertThat(resumo.regra20Reserva()).isEqualByComparingTo("2000.00");
        assertThat(resumo.orcamentos()).hasSize(2);
        assertThat(resumo.orcamentos().get(0).nivelAlerta()).isEqualTo("ATENCAO");
        assertThat(resumo.orcamentos().get(1).nivelAlerta()).isEqualTo("ESTOURADO");
    }

    @Test
    @DisplayName("Deve atualizar progresso e concluir meta financeira ao atingir valor alvo via aporte")
    void deveRegistrarAporteEConcluirMeta() {
        MetaFinanceira meta = new MetaFinanceira(usuario, "Reserva", new BigDecimal("2000.00"), new BigDecimal("1500.00"), new BigDecimal("500.00"));
        when(metaRepository.findByIdAndUsuarioId(10L, 1L)).thenReturn(Optional.of(meta));
        when(metaRepository.save(any(MetaFinanceira.class))).thenAnswer(inv -> inv.getArgument(0));

        MetaFinanceiraResponseDTO resp = planejadorService.registrarAporte(10L, new AporteMetaRequestDTO(new BigDecimal("500.00")));

        assertThat(resp.concluida()).isTrue();
        assertThat(resp.percentualConcluido()).isEqualByComparingTo("100.0");
        assertThat(resp.mesesEstimadosRestantes()).isZero();
    }

    @Test
    @DisplayName("Deve editar meta financeira existente preservando BigDecimal e recalculando prazo")
    void deveAtualizarMetaExistenteComBigDecimal() {
        MetaFinanceira meta = new MetaFinanceira(usuario, "MOTO", new BigDecimal("34.00"), new BigDecimal("50.00"), new BigDecimal("1000.00"));
        when(metaRepository.findByIdAndUsuarioId(15L, 1L)).thenReturn(Optional.of(meta));
        when(metaRepository.save(any(MetaFinanceira.class))).thenAnswer(inv -> inv.getArgument(0));

        MetaFinanceiraResponseDTO resp = planejadorService.atualizarMeta(15L, new MetaFinanceiraRequestDTO(
                "MOTO",
                new BigDecimal("34000.00"),
                new BigDecimal("2000.00"),
                new BigDecimal("1000.00")
        ));

        assertThat(resp.titulo()).isEqualTo("MOTO");
        assertThat(resp.valorAlvo()).isEqualByComparingTo("34000.00");
        assertThat(resp.valorAtual()).isEqualByComparingTo("2000.00");
        assertThat(resp.concluida()).isFalse();
        assertThat(resp.mesesEstimadosRestantes()).isEqualTo(32);
        assertThat(resp.mesesComJurosCompostos()).isLessThan(32);
    }

    @Test
    @DisplayName("Deve projetar fluxo de caixa cruzando virada de ano")
    void deveProjetarProximosMesesCruzandoAno() {
        PlanejadorService serviceFixo = new PlanejadorService(orcamentoRepository, metaRepository, despesaRepository, saldoRepository, despesaService, saldoService) {
            @Override
            protected YearMonth obterMesAnoAtual() {
                return YearMonth.of(2026, 12);
            }
        };

        when(saldoRepository.findByMesAndAnoAndUsuarioId(Mes.DEZEMBRO, 2026, 1L))
                .thenReturn(List.of(new Saldo("Salário", new BigDecimal("5000.00"), Mes.DEZEMBRO, 2026)));
        when(saldoRepository.findByMesAndAnoAndUsuarioId(Mes.JANEIRO, 2027, 1L)).thenReturn(List.of());
        when(despesaRepository.somarTotalPorMesEAnoEUsuario(Mes.DEZEMBRO, 2026, 1L)).thenReturn(new BigDecimal("3000.00"));
        when(despesaRepository.somarTotalPorMesEAnoEUsuario(Mes.JANEIRO, 2027, 1L)).thenReturn(new BigDecimal("1000.00"));
        when(despesaService.somarPreviasFixasMes(Mes.JANEIRO, 2027)).thenReturn(new BigDecimal("1500.00"));

        List<ProjecaoMesResponseDTO> projecao = serviceFixo.projetarProximosMeses(2);

        assertThat(projecao).hasSize(2);
        assertThat(projecao.get(0).mes()).isEqualTo(Mes.DEZEMBRO);
        assertThat(projecao.get(0).saldoProjetado()).isEqualByComparingTo("2000.00");
        assertThat(projecao.get(1).mes()).isEqualTo(Mes.JANEIRO);
        assertThat(projecao.get(1).ano()).isEqualTo(2027);
        assertThat(projecao.get(1).receitasPrevistas()).isEqualByComparingTo("0.00");
        assertThat(projecao.get(1).saldoProjetado()).isEqualByComparingTo("-2500.00");
        assertThat(projecao.get(1).status()).isEqualTo("DEFICIT");
    }

    @Test
    @DisplayName("Deve manter projeção de receitas e despesas fixas até o 12º mês")
    void deveProjetarPorDozeMesesCompletos() {
        PlanejadorService serviceFixo = new PlanejadorService(orcamentoRepository, metaRepository, despesaRepository, saldoRepository, despesaService, saldoService) {
            @Override
            protected YearMonth obterMesAnoAtual() {
                return YearMonth.of(2026, 12);
            }
        };

        when(saldoService.somarPreviaReceitasFixasMes(any(Mes.class), any(Integer.class))).thenReturn(new BigDecimal("4000.00"));
        when(despesaService.somarPreviasFixasMes(any(Mes.class), any(Integer.class))).thenReturn(new BigDecimal("2500.00"));

        List<ProjecaoMesResponseDTO> projecao = serviceFixo.projetarProximosMeses(12);

        assertThat(projecao).hasSize(12);
        ProjecaoMesResponseDTO mes12 = projecao.get(11);
        assertThat(mes12.mes()).isEqualTo(Mes.NOVEMBRO);
        assertThat(mes12.ano()).isEqualTo(2027);
        assertThat(mes12.receitasPrevistas()).isEqualByComparingTo("4000.00");
        assertThat(mes12.previasFixas()).isEqualByComparingTo("2500.00");
        assertThat(mes12.saldoProjetado()).isEqualByComparingTo("1500.00");
    }
}

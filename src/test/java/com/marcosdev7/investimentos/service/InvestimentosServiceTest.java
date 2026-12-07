package com.marcosdev7.investimentos.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Status;
import com.marcosdev7.financas.dto.SobraMesResponseDTO;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.service.CalculoService;
import com.marcosdev7.investimentos.domain.EstrategiaCarteira;
import com.marcosdev7.investimentos.domain.PerfilRiscoInvestimento;
import com.marcosdev7.investimentos.dto.*;
import com.marcosdev7.investimentos.repository.EstrategiaCarteiraRepository;
import com.marcosdev7.openfinance.dto.InvestimentoPluggyDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceVisaoDTO;
import com.marcosdev7.openfinance.service.PluggyOpenFinanceService;
import com.marcosdev7.usuarios.domain.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InvestimentosServiceTest {

    @Mock
    private EstrategiaCarteiraRepository estrategiaRepository;
    @Mock
    private DespesaRepository despesaRepository;
    @Mock
    private CalculoService calculoService;
    @Mock
    private PluggyOpenFinanceService pluggyOpenFinanceService;
    @Mock
    private MercadoDadosService mercadoDadosService;

    @InjectMocks
    private InvestimentosService investimentosService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Deve bloquear conta FREE ao tentar acessar diagnóstico PRO de investimentos")
    void deveBloquearContaFree() {
        Usuario free = new Usuario(2L, "Visitante", "free@email.com", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(free, null, free.getAuthorities())
        );

        assertThatThrownBy(() -> investimentosService.obterResumoCarteira(null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("Deve calcular reserva de emergência em CDB, classificar carteira Pluggy e gerar plano de aporte mensal")
    void deveCalcularReservaCdbEPlanoAporteParaContaPro() {
        Usuario pro = new Usuario(1L, "Marcos", "pro@email.com", "hash");
        pro.alterarPlano("PRO");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(pro, null, pro.getAuthorities())
        );

        InvestimentosService serviceFixo = new InvestimentosService(
                estrategiaRepository, despesaRepository, calculoService, pluggyOpenFinanceService, mercadoDadosService
        ) {
            @Override
            protected YearMonth obterMesAnoAtual() {
                return YearMonth.of(2026, 12);
            }
        };

        Despesa aluguel = new Despesa("Aluguel", Mes.DEZEMBRO, 2026, new BigDecimal("2000.00"), true, LocalDate.of(2026, 12, 5), "Moradia");
        when(estrategiaRepository.findByUsuarioId(1L)).thenReturn(Optional.of(new EstrategiaCarteira(1L)));
        when(despesaRepository.findByMesAndAnoAndUsuarioId(Mes.DEZEMBRO, 2026, 1L)).thenReturn(List.of(aluguel));
        when(calculoService.calculaSobraLivreMes(Mes.DEZEMBRO, 2026)).thenReturn(
                new SobraMesResponseDTO(Mes.DEZEMBRO, new BigDecimal("5000.00"), BigDecimal.ZERO, new BigDecimal("1000.00"), Status.POSITIVO, new BigDecimal("4000.00"))
        );
        when(pluggyOpenFinanceService.obterVisaoCompleta()).thenReturn(new OpenFinanceVisaoDTO(
                List.of(),
                List.of(),
                List.of(
                        new InvestimentoPluggyDTO("1", "CDB Nu Financeira", "FIXED_INCOME", "CDB", "Nubank", new BigDecimal("2000.00"), null, null, null),
                        new InvestimentoPluggyDTO("2", "Tesouro IPCA+ 2032", "TREASURY", "", "Nubank", new BigDecimal("500.00"), null, null, null)
                ),
                new BigDecimal("800.00"), BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("2500.00")
        ));
        when(mercadoDadosService.obterIndicadoresBcb()).thenReturn(
                new IndicadoresMercadoDTO(new BigDecimal("14.25"), new BigDecimal("14.15"), new BigDecimal("0.40"), "03/12 02:00")
        );
        when(mercadoDadosService.obterRadarMercado(anyList())).thenReturn(List.of(
                new AtivoMercadoDTO("MXRF11", "FIIs", new BigDecimal("9.80"), new BigDecimal("-12.5"), new BigDecimal("11.20"), "Desconto vs máxima 52s", "DY 11.20%"),
                new AtivoMercadoDTO("ITUB4", "Ações / ETFs", new BigDecimal("32.00"), new BigDecimal("-11.0"), new BigDecimal("6.50"), "Desconto vs máxima 52s", "DY 6.50%")
        ));

        CarteiraInvestimentosResponseDTO resp = serviceFixo.obterResumoCarteira(null);

        assertThat(resp.gastoFixoMensal()).isEqualByComparingTo("2000.00");
        assertThat(resp.reservaIdealCdb()).isEqualByComparingTo("12000.00");
        assertThat(resp.reservaAtualCdb()).isEqualByComparingTo("2000.00");
        assertThat(resp.faltaReservaCdb()).isEqualByComparingTo("10000.00");
        assertThat(resp.saldoTotalCarteira()).isEqualByComparingTo("2500.00");
        assertThat(resp.aporteConsiderado()).isEqualByComparingTo("1000.00");
        assertThat(resp.rendaPassivaMensalEstimada()).isPositive();
        assertThat(resp.rendaPassivaAnualEstimada()).isEqualByComparingTo(resp.rendaPassivaMensalEstimada().multiply(BigDecimal.valueOf(12)));
        assertThat(resp.coberturaDespesasFixasPct()).isPositive();
        assertThat(resp.planoAporteMensal()).isNotEmpty();
        assertThat(resp.planoAporteMensal().getFirst().ticker()).isEqualTo("CDB-DI");
        assertThat(resp.alertas()).anyMatch(a -> a.contains("Reserva em CDB"));
    }

    @Test
    @DisplayName("Deve recusar estratégia cuja soma dos pesos seja diferente de 100%")
    void deveRecusarEstrategiaInvalida() {
        Usuario pro = new Usuario(1L, "Marcos", "pro@email.com", "hash");
        pro.alterarPlano("PRO");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(pro, null, pro.getAuthorities())
        );

        EstrategiaCarteiraRequestDTO invalid = new EstrategiaCarteiraRequestDTO(6, 50, 30, 30, 10, "MXRF11");
        assertThatThrownBy(() -> investimentosService.salvarEstrategia(invalid))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("100%");
    }

    @Test
    @DisplayName("Deve aplicar perfil de risco Conservador e Arrojado com alocações e reservas recomendadas")
    void deveAplicarPerfisDeRiscoConservadorEArrojado() {
        Usuario pro = new Usuario(1L, "Marcos", "pro@email.com", "hash");
        pro.alterarPlano("PRO");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(pro, null, pro.getAuthorities())
        );

        EstrategiaCarteira estrategia = new EstrategiaCarteira(1L);
        when(estrategiaRepository.findByUsuarioId(1L)).thenReturn(Optional.of(estrategia));
        when(despesaRepository.findByMesAndAnoAndUsuarioId(any(), anyInt(), eq(1L))).thenReturn(List.of());
        when(mercadoDadosService.obterIndicadoresBcb()).thenReturn(new IndicadoresMercadoDTO(null, null, null, null));
        when(mercadoDadosService.obterRadarMercado(anyList())).thenReturn(List.of());

        CarteiraInvestimentosResponseDTO conservador = investimentosService.aplicarPerfilRisco(PerfilRiscoInvestimento.CONSERVADOR);
        assertThat(conservador.perfilRisco()).isEqualTo(PerfilRiscoInvestimento.CONSERVADOR);
        assertThat(conservador.mesesReserva()).isEqualTo(9);
        assertThat(conservador.pctLiquidez()).isEqualTo(60);
        assertThat(conservador.pctTesouro()).isEqualTo(30);
        assertThat(conservador.perfisDisponiveis()).hasSize(4);

        CarteiraInvestimentosResponseDTO arrojado = investimentosService.aplicarPerfilRisco(PerfilRiscoInvestimento.ARROJADO);
        assertThat(arrojado.perfilRisco()).isEqualTo(PerfilRiscoInvestimento.ARROJADO);
        assertThat(arrojado.mesesReserva()).isEqualTo(4);
        assertThat(arrojado.pctAcoes()).isEqualTo(40);
        assertThat(arrojado.pctFiis()).isEqualTo(25);

        CarteiraInvestimentosResponseDTO arca = investimentosService.aplicarPerfilRisco(PerfilRiscoInvestimento.ARCA);
        assertThat(arca.perfilRisco()).isEqualTo(PerfilRiscoInvestimento.ARCA);
        assertThat(arca.mesesReserva()).isEqualTo(6);
        assertThat(arca.pctLiquidez()).isEqualTo(25);
        assertThat(arca.pctTesouro()).isEqualTo(25);
        assertThat(arca.pctFiis()).isEqualTo(25);
        assertThat(arca.pctAcoes()).isEqualTo(25);
        assertThat(arca.patrimonioLiberdadeFinanceira()).isNotNull();
    }

    @Test
    @DisplayName("Deve classificar FIIs da Pluggy mesmo quando vierem como EQUITY/REAL_ESTATE_FUND ou por ticker B3 terminado em 11")
    void deveClassificarFiisEAcoesPluggyCorretamente() {
        InvestimentoPluggyDTO fiiSubtypeRealEstate = new InvestimentoPluggyDTO(
                "f1", "Maxi Renda", "EQUITY", "REAL_ESTATE_FUND", "Nubank", new BigDecimal("962.50"), null, null, null);
        InvestimentoPluggyDTO fiiPorTicker = new InvestimentoPluggyDTO(
                "f2", "CPTS11 · Capitania Securities II", "EQUITY", "STOCK", "Nubank", new BigDecimal("689.00"), null, null, null);
        InvestimentoPluggyDTO fiiPorDescricao = new InvestimentoPluggyDTO(
                "f3", "Fundo Imobiliário XP Malls", "MUTUAL_FUND", "", "XP", new BigDecimal("500.00"), null, null, null);
        InvestimentoPluggyDTO acao = new InvestimentoPluggyDTO(
                "a1", "ITUB4 · Itaú Unibanco", "EQUITY", "STOCK", "Nubank", new BigDecimal("460.56"), null, null, null);
        InvestimentoPluggyDTO unit = new InvestimentoPluggyDTO(
                "a2", "TAEE11 · Taesa Unit", "EQUITY", "STOCK", "Nubank", new BigDecimal("300.00"), null, null, null);
        InvestimentoPluggyDTO etf = new InvestimentoPluggyDTO(
                "a3", "IVVB11", "EQUITY", "ETF", "Nubank", new BigDecimal("400.00"), null, null, null);
        InvestimentoPluggyDTO tesouro = new InvestimentoPluggyDTO(
                "t1", "Tesouro IPCA+ 2035", "FIXED_INCOME", "", "Nubank", new BigDecimal("180.54"), null, null, null);
        InvestimentoPluggyDTO cdb = new InvestimentoPluggyDTO(
                "c1", "Caixinha RDB", "FIXED_INCOME", "CDB", "Nubank", new BigDecimal("688.84"), null, null, null);

        assertThat(InvestimentosService.classificarInvestimentoPluggy(fiiSubtypeRealEstate)).isEqualTo("FIIS");
        assertThat(InvestimentosService.classificarInvestimentoPluggy(fiiPorTicker)).isEqualTo("FIIS");
        assertThat(InvestimentosService.classificarInvestimentoPluggy(fiiPorDescricao)).isEqualTo("FIIS");
        assertThat(InvestimentosService.classificarInvestimentoPluggy(acao)).isEqualTo("ACOES");
        assertThat(InvestimentosService.classificarInvestimentoPluggy(unit)).isEqualTo("ACOES");
        assertThat(InvestimentosService.classificarInvestimentoPluggy(etf)).isEqualTo("ACOES");
        assertThat(InvestimentosService.classificarInvestimentoPluggy(tesouro)).isEqualTo("TESOURO");
        assertThat(InvestimentosService.classificarInvestimentoPluggy(cdb)).isEqualTo("LIQUIDEZ");
    }

    @Test
    @DisplayName("Deve sugerir troca inteligente quando ação estiver esticada/concentrada/no lucro e proteger ativo barato contra venda")
    void deveGerarSinaisInteligentesDeVendaOuManter() {
        Usuario pro = new Usuario(1L, "Marcos", "pro@email.com", "hash");
        pro.alterarPlano("PRO");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(pro, null, pro.getAuthorities())
        );

        InvestimentosService serviceFixo = new InvestimentosService(
                estrategiaRepository, despesaRepository, calculoService, pluggyOpenFinanceService, mercadoDadosService
        ) {
            @Override
            protected YearMonth obterMesAnoAtual() {
                return YearMonth.of(2026, 12);
            }
        };

        when(estrategiaRepository.findByUsuarioId(1L)).thenReturn(Optional.of(new EstrategiaCarteira(1L)));
        when(despesaRepository.findByMesAndAnoAndUsuarioId(Mes.DEZEMBRO, 2026, 1L)).thenReturn(List.of());
        when(pluggyOpenFinanceService.obterVisaoCompleta()).thenReturn(new OpenFinanceVisaoDTO(
                List.of(),
                List.of(),
                List.of(
                        new InvestimentoPluggyDTO("1", "CDB Nu", "FIXED_INCOME", "CDB", "Nubank", new BigDecimal("4000.00"), new BigDecimal("100.00"), null, null),
                        new InvestimentoPluggyDTO("1b", "Tesouro Selic", "TREASURY", "", "Nubank", new BigDecimal("2500.00"), new BigDecimal("120.00"), null, null),
                        new InvestimentoPluggyDTO("2", "ITUB4 · Itaú", "EQUITY", "STOCK", "Nubank", new BigDecimal("6500.00"), new BigDecimal("450.00"), null, null),
                        new InvestimentoPluggyDTO("3", "MXRF11 · Maxi Renda", "EQUITY", "REAL_ESTATE_FUND", "Nubank", new BigDecimal("500.00"), new BigDecimal("-40.00"), null, null)
                ),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("13500.00")
        ));
        when(mercadoDadosService.obterIndicadoresBcb()).thenReturn(
                new IndicadoresMercadoDTO(new BigDecimal("14.25"), new BigDecimal("14.15"), new BigDecimal("0.40"), "07/12 19:00")
        );
        when(mercadoDadosService.obterRadarMercado(anyList())).thenReturn(List.of(
                new AtivoMercadoDTO("ITUB4", "Ações / ETFs", new BigDecimal("40.00"), new BigDecimal("-0.5"), new BigDecimal("4.20"),
                        new BigDecimal("28.00"), new BigDecimal("-42.9"), "BESST • Bancos", "AGUARDAR", "Perto da máxima 52s", ""),
                new AtivoMercadoDTO("MXRF11", "FIIs", new BigDecimal("8.75"), new BigDecimal("-15.0"), new BigDecimal("11.50"),
                        new BigDecimal("10.50"), new BigDecimal("16.7"), "Real Estate • FII", "COMPRA FORTE", "Abaixo do Teto + Desconto", "")
        ));

        CarteiraInvestimentosResponseDTO resp = serviceFixo.obterResumoCarteira(new BigDecimal("800.00"));
        assertThat(resp.sugestoesVendaTroca()).hasSize(2);

        SugestaoVendaTrocaDTO sinalItub4 = resp.sugestoesVendaTroca().get(0);
        assertThat(sinalItub4.ativoOrigem()).contains("ITUB4");
        assertThat(sinalItub4.acao()).isEqualTo("AVALIAR VENDA / TROCA");
        assertThat(sinalItub4.scoreVenda()).isGreaterThanOrEqualTo(70);
        assertThat(sinalItub4.valorSugeridoTroca()).isPositive();
        assertThat(sinalItub4.ativoDestinoSugerido()).contains("MXRF11");

        SugestaoVendaTrocaDTO sinalMxrf11 = resp.sugestoesVendaTroca().get(1);
        assertThat(sinalMxrf11.ativoOrigem()).contains("MXRF11");
        assertThat(sinalMxrf11.acao()).contains("NÃO VENDER");
        assertThat(sinalMxrf11.scoreVenda()).isLessThan(45);
        assertThat(sinalMxrf11.valorSugeridoTroca()).isNull();
    }
}

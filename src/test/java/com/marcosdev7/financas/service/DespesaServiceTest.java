package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.dto.DespesaRequestDTO;
import com.marcosdev7.financas.dto.DespesaResponseDTO;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DespesaServiceTest {

    @Mock
    private DespesaRepository despesaRepository;

    @InjectMocks
    private DespesaService despesaService;

    private final Usuario usuarioPadrao = new Usuario(1L, "Marcos Paulo", "marcos@email.com", "hash");

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuarioPadrao, null, usuarioPadrao.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Deve listar despesas paginadas do usuário autenticado convertidas para DespesaResponseDTO")
    void deveListarDespesasPaginadas() {
        Pageable pageable = PageRequest.of(0, 10);
        Despesa despesa = new Despesa(
                1L,
                "Internet",
                Mes.MAIO,
                LocalDate.of(2026, 5, 10),
                false,
                true,
                new BigDecimal("120.00"),
                "Moradia"
        );
        when(despesaRepository.findByUsuarioId(1L, pageable)).thenReturn(new PageImpl<>(List.of(despesa)));

        Page<DespesaResponseDTO> resultado = despesaService.listarDespesas(pageable);

        assertThat(resultado.getContent()).hasSize(1);
        DespesaResponseDTO dto = resultado.getContent().getFirst();
        assertThat(dto.id()).isEqualTo(1L);
        assertThat(dto.descricao()).isEqualTo("Internet");
        assertThat(dto.valor()).isEqualByComparingTo("120.00");
        assertThat(dto.mes()).isEqualTo(Mes.MAIO);
        assertThat(dto.isFixa()).isTrue();
        assertThat(dto.isPaga()).isFalse();
        verify(despesaRepository).findByUsuarioId(1L, pageable);
    }

    @Test
    @DisplayName("Deve encontrar despesa por ID quando pertencer ao usuário autenticado")
    void deveEncontrarDespesaPorId() {
        Despesa despesa = new Despesa(
                1L, "Luz", Mes.MAIO, LocalDate.of(2026, 5, 15),
                false, true, new BigDecimal("200.00"), "Moradia"
        );
        when(despesaRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(despesa));

        Despesa encontrada = despesaService.encontrarDespesa(1L);

        assertThat(encontrada).isSameAs(despesa);
    }

    @Test
    @DisplayName("Deve lançar NoSuchElementException ao buscar despesa inexistente")
    void deveLancarExcecaoQuandoDespesaNaoEncontrada() {
        when(despesaRepository.findByIdAndUsuarioId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> despesaService.encontrarDespesa(99L))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("Deve cadastrar nova despesa com isPaga false e vinculada ao usuário autenticado")
    void deveCadastrarDespesa() {
        LocalDate vencimento = LocalDate.of(2026, 5, 20);
        DespesaRequestDTO request = new DespesaRequestDTO(
                "Supermercado",
                new BigDecimal("850.00"),
                Mes.MAIO,
                vencimento,
                false,
                "Alimentação"
        );

        when(despesaRepository.save(any(Despesa.class))).thenAnswer(invocation -> {
            Despesa salva = invocation.getArgument(0);
            return new Despesa(
                    10L,
                    salva.getDescricao(),
                    salva.getMes(),
                    salva.getDataVencimento(),
                    salva.getIsPaga(),
                    salva.getIsFixa(),
                    salva.getValor(),
                    salva.getCategoria()
            );
        });

        DespesaResponseDTO response = despesaService.cadastrarDespesas(request);

        ArgumentCaptor<Despesa> captor = ArgumentCaptor.forClass(Despesa.class);
        verify(despesaRepository).save(captor.capture());
        assertThat(captor.getValue().getIsPaga()).isFalse();
        assertThat(captor.getValue().getUsuario()).isSameAs(usuarioPadrao);

        assertThat(response.id()).isEqualTo(10L);
        assertThat(response.descricao()).isEqualTo("Supermercado");
        assertThat(response.valor()).isEqualByComparingTo("850.00");
        assertThat(response.mes()).isEqualTo(Mes.MAIO);
        assertThat(response.dataVencimento()).isEqualTo(vencimento);
        assertThat(response.isFixa()).isFalse();
        assertThat(response.categoria()).isEqualTo("Alimentação");
        assertThat(response.isPaga()).isFalse();
    }

    @Test
    @DisplayName("Deve atualizar os dados de uma despesa existente")
    void deveAtualizarDespesa() {
        Despesa existente = new Despesa(
                1L, "Aluguel", Mes.MAIO, LocalDate.of(2026, 5, 5),
                false, true, new BigDecimal("1500.00"), "Moradia"
        );
        DespesaRequestDTO atualizacao = new DespesaRequestDTO(
                "Aluguel Reajustado",
                new BigDecimal("1600.00"),
                null,
                null,
                null,
                null
        );

        when(despesaRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(existente));
        when(despesaRepository.save(existente)).thenReturn(existente);

        DespesaResponseDTO response = despesaService.atualizarDespesas(1L, atualizacao);

        assertThat(response.descricao()).isEqualTo("Aluguel Reajustado");
        assertThat(response.valor()).isEqualByComparingTo("1600.00");
        assertThat(response.mes()).isEqualTo(Mes.MAIO);
        verify(despesaRepository).save(existente);
    }

    @Test
    @DisplayName("Deve deletar uma despesa existente")
    void deveDeletarDespesa() {
        Despesa existente = new Despesa(
                1L, "Academia", Mes.MAIO, LocalDate.of(2026, 5, 10),
                false, true, new BigDecimal("110.00"), "Saúde"
        );
        when(despesaRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(existente));

        despesaService.deletarDespesas(1L);

        verify(despesaRepository).delete(existente);
    }

    @Test
    @DisplayName("Deve marcar uma despesa como paga")
    void devePagarDespesa() {
        Despesa despesa = new Despesa(
                1L, "Luz", Mes.MAIO, LocalDate.of(2026, 5, 10),
                false, true, new BigDecimal("190.00"), "Moradia"
        );
        when(despesaRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(despesa));
        when(despesaRepository.save(despesa)).thenReturn(despesa);

        DespesaResponseDTO response = despesaService.pagarDespesa(1L);

        assertThat(response.isPaga()).isTrue();
        assertThat(despesa.getIsPaga()).isTrue();
        verify(despesaRepository).save(despesa);
    }

    @Test
    @DisplayName("Deve estornar uma despesa paga voltando isPaga para false")
    void deveEstornarDespesa() {
        Despesa despesa = new Despesa(
                1L, "Luz", Mes.MAIO, LocalDate.of(2026, 5, 10),
                true, true, new BigDecimal("190.00"), "Moradia"
        );
        when(despesaRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(despesa));
        when(despesaRepository.save(despesa)).thenReturn(despesa);

        DespesaResponseDTO response = despesaService.estornarDespesa(1L);

        assertThat(response.isPaga()).isFalse();
        assertThat(despesa.getIsPaga()).isFalse();
        verify(despesaRepository).save(despesa);
    }

    @Test
    @DisplayName("Deve somar apenas as despesas pagas do mês em somarSaidaMes")
    void deveSomarApenasDespesasPagasDoMes() {
        Despesa paga1 = new Despesa(
                1L, "Aluguel", Mes.MAIO, LocalDate.of(2026, 5, 5),
                true, true, new BigDecimal("1500.00"), "Moradia"
        );
        Despesa paga2 = new Despesa(
                2L, "Internet", Mes.MAIO, LocalDate.of(2026, 5, 10),
                true, true, new BigDecimal("120.50"), "Moradia"
        );
        Despesa pendente = new Despesa(
                3L, "Cartão", Mes.MAIO, LocalDate.of(2026, 5, 25),
                false, false, new BigDecimal("900.00"), "Outros"
        );

        when(despesaRepository.findByMesAndUsuarioId(Mes.MAIO, 1L)).thenReturn(List.of(paga1, paga2, pendente));

        BigDecimal totalSaidas = despesaService.somarSaidaMes(Mes.MAIO);

        assertThat(totalSaidas).isEqualByComparingTo("1620.50");
    }

    @Test
    @DisplayName("Deve retornar zero em somarSaidaMes quando não houver despesas pagas")
    void deveRetornarZeroQuandoNaoHouverDespesasPagas() {
        when(despesaRepository.findByMesAndUsuarioId(Mes.MAIO, 1L)).thenReturn(List.of());

        BigDecimal totalSaidas = despesaService.somarSaidaMes(Mes.MAIO);

        assertThat(totalSaidas).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Deve retornar o total bruto do mês quando o repositório retornar valor")
    void deveRetornarTotalBrutoDoMes() {
        when(despesaRepository.somarTotalPorMesEUsuario(Mes.MAIO, 1L)).thenReturn(new BigDecimal("2520.50"));

        BigDecimal totalBruto = despesaService.somarTotalBruto(Mes.MAIO);

        assertThat(totalBruto).isEqualByComparingTo("2520.50");
    }

    @Test
    @DisplayName("Deve retornar BigDecimal.ZERO em somarTotalBruto quando o repositório retornar null")
    void deveRetornarZeroQuandoTotalBrutoForNull() {
        when(despesaRepository.somarTotalPorMesEUsuario(Mes.MAIO, 1L)).thenReturn(null);

        BigDecimal totalBruto = despesaService.somarTotalBruto(Mes.MAIO);

        assertThat(totalBruto).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Fail-closed: deve recusar qualquer operação quando não houver usuário autenticado")
    void deveRecusarOperacoesSemUsuarioAutenticado() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> despesaService.listarDespesas(PageRequest.of(0, 10)))
                .isInstanceOf(BadCredentialsException.class);
        assertThatThrownBy(() -> despesaService.encontrarDespesa(1L))
                .isInstanceOf(BadCredentialsException.class);
        assertThatThrownBy(() -> despesaService.somarSaidaMes(Mes.MAIO))
                .isInstanceOf(BadCredentialsException.class);
        assertThatThrownBy(() -> despesaService.somarTotalBruto(Mes.MAIO))
                .isInstanceOf(BadCredentialsException.class);
        verifyNoInteractions(despesaRepository);
    }

    @Test
    @DisplayName("Não deve permitir que um membro autenticado edite, pague, estorne ou exclua despesa de outro usuário")
    void naoDevePermitirMutacaoDeDespesaDeOutroUsuario() {
        Usuario membroB = new Usuario(2L, "Ana", "ana@email.com", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(membroB, null, membroB.getAuthorities())
        );

        try {
            when(despesaRepository.findByIdAndUsuarioId(100L, 2L)).thenReturn(Optional.empty());
            DespesaRequestDTO req = new DespesaRequestDTO("Alterada", new BigDecimal("10.00"), Mes.DEZEMBRO, LocalDate.now(), false, "Outros");

            assertThatThrownBy(() -> despesaService.atualizarDespesas(100L, req)).isInstanceOf(NoSuchElementException.class);
            assertThatThrownBy(() -> despesaService.pagarDespesa(100L)).isInstanceOf(NoSuchElementException.class);
            assertThatThrownBy(() -> despesaService.estornarDespesa(100L)).isInstanceOf(NoSuchElementException.class);
            assertThatThrownBy(() -> despesaService.deletarDespesas(100L)).isInstanceOf(NoSuchElementException.class);

            verify(despesaRepository, never()).save(any());
            verify(despesaRepository, never()).delete(any());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("Deve gerar prévia de despesas fixas no próximo mês sem duplicar despesas já cadastradas")
    void deveGerarPreviaDespesasFixasNoProximoMesSemDuplicar() {
        Mes mesAtual = Mes.values()[LocalDate.now().getMonthValue() - 1];
        Mes proximoMes = mesAtual.proximo();

        Despesa fixaPendentePrevia = new Despesa(
                10L, "Aluguel", mesAtual, LocalDate.of(2026, 11, 5),
                true, true, new BigDecimal("1800.00"), "Moradia"
        );
        Despesa fixaJaLancada = new Despesa(
                11L, "Internet", mesAtual, LocalDate.of(2026, 11, 10),
                true, true, new BigDecimal("120.00"), "Moradia"
        );
        Despesa variavelAtual = new Despesa(
                12L, "Presente", mesAtual, LocalDate.of(2026, 11, 18),
                true, false, new BigDecimal("250.00"), "Lazer"
        );
        Despesa jaExistenteNoProximoMes = new Despesa(
                20L, "  internet ", proximoMes, LocalDate.of(2026, 12, 10),
                false, true, new BigDecimal("120.00"), "Moradia"
        );

        when(despesaRepository.findByMesAndUsuarioId(mesAtual, 1L))
                .thenReturn(List.of(fixaPendentePrevia, fixaJaLancada, variavelAtual));
        when(despesaRepository.findByMesAndUsuarioId(proximoMes, 1L))
                .thenReturn(List.of(jaExistenteNoProximoMes));

        List<DespesaResponseDTO> previas = despesaService.listarPreviasMes(proximoMes);
        BigDecimal totalPrevia = despesaService.somarPreviasFixasMes(proximoMes);

        assertThat(previas).hasSize(1);
        DespesaResponseDTO item = previas.getFirst();
        assertThat(item.id()).isNull();
        assertThat(item.descricao()).isEqualTo("Aluguel");
        assertThat(item.mes()).isEqualTo(proximoMes);
        assertThat(item.dataVencimento()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(item.isFixa()).isTrue();
        assertThat(item.isPaga()).isFalse();
        assertThat(item.isPrevia()).isTrue();
        assertThat(totalPrevia).isEqualByComparingTo("1800.00");
        assertThat(despesaService.listarPreviasMes(mesAtual)).isEmpty();
    }

    @Test
    @DisplayName("Deve projetar em cadeia para 2 meses à frente (ex.: Dezembro -> Janeiro) respeitando adições, reajustes e remoção de fixas")
    void deveProjetarEmCadeiaParaDoisMesesAFrente() {
        Mes mesAtual = Mes.values()[LocalDate.now().getMonthValue() - 1];
        Mes mesMais1 = mesAtual.proximo();
        Mes mesMais2 = mesMais1.proximo();
        Mes mesPassado = mesAtual.anterior();

        Despesa internetAtual = new Despesa(
                10L, "Internet", mesAtual, LocalDate.of(2026, 11, 10),
                true, true, new BigDecimal("120.00"), "Moradia"
        );
        Despesa streamingCancelado = new Despesa(
                11L, "Streaming", mesAtual, LocalDate.of(2026, 11, 15),
                true, true, new BigDecimal("45.00"), "Lazer"
        );

        // No mês +1: usuário reajustou Internet para não-fixa? Não: criou Aluguel fixo em Dezembro e desmarcou Streaming como não fixa
        Despesa aluguelDezembro = new Despesa(
                20L, "Aluguel", mesMais1, LocalDate.of(2026, 12, 5),
                false, true, new BigDecimal("2100.00"), "Moradia"
        );
        Despesa streamingUltimaParcela = new Despesa(
                21L, "Streaming", mesMais1, LocalDate.of(2026, 12, 15),
                false, false, new BigDecimal("45.00"), "Lazer"
        );

        when(despesaRepository.findByMesAndUsuarioId(mesAtual, 1L))
                .thenReturn(List.of(internetAtual, streamingCancelado));
        when(despesaRepository.findByMesAndUsuarioId(mesMais1, 1L))
                .thenReturn(List.of(aluguelDezembro, streamingUltimaParcela));
        when(despesaRepository.findByMesAndUsuarioId(mesMais2, 1L))
                .thenReturn(List.of());

        List<DespesaResponseDTO> previasJan = despesaService.listarPreviasMes(mesMais2);

        assertThat(previasJan).hasSize(2);
        assertThat(previasJan).extracting(DespesaResponseDTO::descricao)
                .containsExactly("Internet", "Aluguel");
        assertThat(previasJan.get(0).mesOrigem()).isEqualTo(mesAtual);
        assertThat(previasJan.get(0).dataVencimento()).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(previasJan.get(1).mesOrigem()).isEqualTo(mesMais1);
        assertThat(previasJan.get(1).dataVencimento()).isEqualTo(LocalDate.of(2027, 1, 5));
        assertThat(despesaService.somarPreviasFixasMes(mesMais2)).isEqualByComparingTo("2220.00");

        // Mês passado não deve gerar prévia
        assertThat(despesaService.listarPreviasMes(mesPassado)).isEmpty();
    }

    @Test
    @DisplayName("Deve gerar parcelas mensais sequenciais cruzando virada de ano quando totalParcelas > 1")
    void deveCadastrarDespesaParceladaCruzandoAno() {
        DespesaRequestDTO req = new DespesaRequestDTO(
                "Notebook",
                new BigDecimal("500.00"),
                Mes.NOVEMBRO,
                LocalDate.of(2026, 11, 15),
                false,
                "Outros",
                2026,
                4
        );

        when(despesaRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        DespesaResponseDTO primeira = despesaService.cadastrarDespesas(req);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Despesa>> captor = ArgumentCaptor.forClass(List.class);
        verify(despesaRepository).saveAll(captor.capture());

        List<Despesa> geradas = captor.getValue();
        assertThat(geradas).hasSize(4);
        assertThat(geradas).extracting(Despesa::getMes)
                .containsExactly(Mes.NOVEMBRO, Mes.DEZEMBRO, Mes.JANEIRO, Mes.FEVEREIRO);
        assertThat(geradas).extracting(Despesa::getAno)
                .containsExactly(2026, 2026, 2027, 2027);
        assertThat(geradas).extracting(Despesa::getParcelaAtual)
                .containsExactly(1, 2, 3, 4);
        assertThat(geradas.getFirst().getGrupoParcelamento()).isNotBlank();
        assertThat(primeira.parcelaAtual()).isEqualTo(1);
        assertThat(primeira.totalParcelas()).isEqualTo(4);
    }

    @Test
    @DisplayName("Deve recusar cadastrar despesa fixa e parcelada ao mesmo tempo")
    void deveRecusarDespesaFixaEParcelada() {
        DespesaRequestDTO req = new DespesaRequestDTO(
                "Invalido",
                new BigDecimal("100.00"),
                Mes.DEZEMBRO,
                LocalDate.of(2026, 12, 10),
                true,
                "Outros",
                2026,
                3
        );

        assertThatThrownBy(() -> despesaService.cadastrarDespesas(req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Despesa fixa não pode ser parcelada");
    }
}

package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.dto.SaldoRequestDTO;
import com.marcosdev7.financas.dto.SaldoResponseDTO;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SaldoServiceTest {

    @Mock
    private SaldoRepository saldoRepository;

    @InjectMocks
    private SaldoService saldoService;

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
    @DisplayName("Deve cadastrar e salvar um novo saldo vinculado ao usuário autenticado")
    void deveCadastrarSaldo() {
        SaldoRequestDTO request = new SaldoRequestDTO("Salário", new BigDecimal("6000.00"), Mes.MAIO, 2026);
        Saldo salvo = new Saldo(1L, "Salário", new BigDecimal("6000.00"), Mes.MAIO, 2026);
        when(saldoRepository.save(any(Saldo.class))).thenReturn(salvo);

        Saldo resultado = saldoService.cadastrarSaldo(request);

        assertThat(resultado.getId()).isEqualTo(1L);
        assertThat(resultado.getDescricao()).isEqualTo("Salário");
        assertThat(resultado.getValor()).isEqualByComparingTo("6000.00");
        assertThat(resultado.getMes()).isEqualTo(Mes.MAIO);
        assertThat(resultado.getAno()).isEqualTo(2026);
        verify(saldoRepository).save(any(Saldo.class));
    }

    @Test
    @DisplayName("Deve somar todas as entradas de um determinado mês")
    void deveSomarTotalEntradasDoMes() {
        Saldo salario = new Saldo(1L, "Salário", new BigDecimal("5000.00"), Mes.MAIO, 2026);
        Saldo freela = new Saldo(2L, "Freelance", new BigDecimal("1250.75"), Mes.MAIO, 2026);
        when(saldoRepository.findByMesAndUsuarioId(Mes.MAIO, 1L)).thenReturn(List.of(salario, freela));

        BigDecimal total = saldoService.somarTotalEntradas(Mes.MAIO);

        assertThat(total).isEqualByComparingTo("6250.75");
    }

    @Test
    @DisplayName("Deve retornar zero ao somar entradas de mês sem registros")
    void deveRetornarZeroQuandoMesNaoTiverEntradas() {
        when(saldoRepository.findByMesAndUsuarioId(Mes.JANEIRO, 1L)).thenReturn(List.of());

        BigDecimal total = saldoService.somarTotalEntradas(Mes.JANEIRO);

        assertThat(total).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Deve listar todos os saldos do usuário convertidos para SaldoResponseDTO")
    void deveListarSaldos() {
        Saldo saldo1 = new Saldo(1L, "Salário", new BigDecimal("5000.00"), Mes.MAIO, 2026);
        Saldo saldo2 = new Saldo(2L, "Extra", new BigDecimal("800.00"), Mes.JUNHO, 2026);
        when(saldoRepository.findByUsuarioId(1L)).thenReturn(List.of(saldo1, saldo2));

        List<SaldoResponseDTO> lista = saldoService.listarSaldos();

        assertThat(lista).hasSize(2);
        assertThat(lista.get(0).id()).isEqualTo(1L);
        assertThat(lista.get(0).descricao()).isEqualTo("Salário");
        assertThat(lista.get(1).id()).isEqualTo(2L);
        assertThat(lista.get(1).descricao()).isEqualTo("Extra");
    }

    @Test
    @DisplayName("Deve deletar um saldo existente pelo ID")
    void deveDeletarSaldo() {
        Saldo existente = new Saldo(1L, "Salário", new BigDecimal("5000.00"), Mes.MAIO, 2026);
        when(saldoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(existente));

        saldoService.deletarSaldos(1L);

        verify(saldoRepository).delete(existente);
    }

    @Test
    @DisplayName("Deve lançar NoSuchElementException ao tentar deletar saldo inexistente")
    void deveLancarExcecaoAoDeletarSaldoInexistente() {
        when(saldoRepository.findByIdAndUsuarioId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> saldoService.deletarSaldos(99L))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("Deve atualizar um saldo existente e retornar SaldoResponseDTO")
    void deveAtualizarSaldo() {
        Saldo existente = new Saldo(1L, "Salário", new BigDecimal("5000.00"), Mes.MAIO, 2026);
        SaldoRequestDTO dto = new SaldoRequestDTO("Salário Novo", new BigDecimal("5800.00"), Mes.MAIO, 2026);

        when(saldoRepository.findByIdAndUsuarioId(1L, 1L)).thenReturn(Optional.of(existente));
        when(saldoRepository.save(existente)).thenReturn(existente);

        SaldoResponseDTO atualizado = saldoService.atualizarSaldos(1L, dto);

        assertThat(atualizado.id()).isEqualTo(1L);
        assertThat(atualizado.descricao()).isEqualTo("Salário Novo");
        assertThat(atualizado.valor()).isEqualByComparingTo("5800.00");
        verify(saldoRepository).save(existente);
    }

    @Test
    @DisplayName("Deve lançar NoSuchElementException ao tentar atualizar saldo inexistente")
    void deveLancarExcecaoAoAtualizarSaldoInexistente() {
        SaldoRequestDTO dto = new SaldoRequestDTO("Salário", new BigDecimal("5000.00"), Mes.MAIO, 2026);
        when(saldoRepository.findByIdAndUsuarioId(99L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> saldoService.atualizarSaldos(99L, dto))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("Fail-closed: deve recusar qualquer operação de saldo sem usuário autenticado")
    void deveRecusarOperacoesDeSaldoSemUsuarioAutenticado() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> saldoService.listarSaldos())
                .isInstanceOf(BadCredentialsException.class);
        assertThatThrownBy(() -> saldoService.somarTotalEntradas(Mes.MAIO))
                .isInstanceOf(BadCredentialsException.class);
        assertThatThrownBy(() -> saldoService.deletarSaldos(1L))
                .isInstanceOf(BadCredentialsException.class);
        verifyNoInteractions(saldoRepository);
    }

    @Test
    @DisplayName("Não deve permitir que um membro autenticado edite ou exclua receita de outro usuário")
    void naoDevePermitirMutacaoDeSaldoDeOutroUsuario() {
        Usuario membroB = new Usuario(2L, "Ana", "ana@email.com", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(membroB, null, membroB.getAuthorities())
        );

        try {
            when(saldoRepository.findByIdAndUsuarioId(200L, 2L)).thenReturn(Optional.empty());
            SaldoRequestDTO dto = new SaldoRequestDTO("Alterado", new BigDecimal("1.00"), Mes.DEZEMBRO, 2026);

            assertThatThrownBy(() -> saldoService.atualizarSaldos(200L, dto)).isInstanceOf(NoSuchElementException.class);
            assertThatThrownBy(() -> saldoService.deletarSaldos(200L)).isInstanceOf(NoSuchElementException.class);

            verify(saldoRepository, never()).save(any());
            verify(saldoRepository, never()).delete(any());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("Deve gerar parcelas mensais sequenciais de receita cruzando virada de ano")
    @SuppressWarnings("unchecked")
    void deveGerarParcelasDeReceitaCruzandoAno() {
        SaldoRequestDTO dto = new SaldoRequestDTO(
                "Dívida do meu irmão",
                new BigDecimal("250.00"),
                Mes.NOVEMBRO,
                2026,
                false,
                false,
                3
        );
        when(saldoRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        Saldo primeiro = saldoService.cadastrarSaldo(dto);

        ArgumentCaptor<List<Saldo>> captor = ArgumentCaptor.forClass(List.class);
        verify(saldoRepository).saveAll(captor.capture());
        List<Saldo> parcelas = captor.getValue();

        assertThat(parcelas).hasSize(3);
        assertThat(primeiro).isSameAs(parcelas.getFirst());
        assertThat(parcelas.get(0).getMes()).isEqualTo(Mes.NOVEMBRO);
        assertThat(parcelas.get(0).getAno()).isEqualTo(2026);
        assertThat(parcelas.get(1).getMes()).isEqualTo(Mes.DEZEMBRO);
        assertThat(parcelas.get(1).getAno()).isEqualTo(2026);
        assertThat(parcelas.get(2).getMes()).isEqualTo(Mes.JANEIRO);
        assertThat(parcelas.get(2).getAno()).isEqualTo(2027);
        assertThat(parcelas).allSatisfy(p -> {
            assertThat(p.getIsRecebida()).isFalse();
            assertThat(p.getIsFixa()).isFalse();
            assertThat(p.getTotalParcelas()).isEqualTo(3);
            assertThat(p.getGrupoParcelamento()).isNotBlank();
        });
        assertThat(parcelas.stream().map(Saldo::getGrupoParcelamento).distinct()).hasSize(1);
    }

    @Test
    @DisplayName("Deve recusar receita marcada como fixa e parcelada ao mesmo tempo")
    void deveRecusarReceitaFixaEParcelada() {
        SaldoRequestDTO dto = new SaldoRequestDTO(
                "Conflito",
                new BigDecimal("1000.00"),
                Mes.DEZEMBRO,
                2026,
                true,
                true,
                5
        );

        assertThatThrownBy(() -> saldoService.cadastrarSaldo(dto))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(saldoRepository);
    }

    @Test
    @DisplayName("Deve marcar receita como recebida e permitir estornar recebimento")
    void deveAlternarRecebimentoReceita() {
        Saldo receita = new Saldo("Freela", new BigDecimal("600.00"), Mes.DEZEMBRO, 2026, false, false);
        when(saldoRepository.findByIdAndUsuarioId(10L, 1L)).thenReturn(Optional.of(receita));
        when(saldoRepository.save(any(Saldo.class))).thenAnswer(inv -> inv.getArgument(0));

        SaldoResponseDTO recebida = saldoService.marcarComoRecebido(10L);
        assertThat(recebida.isRecebida()).isTrue();

        SaldoResponseDTO estornada = saldoService.estornarRecebimento(10L);
        assertThat(estornada.isRecebida()).isFalse();
    }

    @Test
    @DisplayName("Deve projetar prévias de receitas fixas sem duplicar quando o mês já tiver ajuste manual")
    void deveProjetarPreviasReceitasFixasSemDuplicar() {
        SaldoService serviceFixo = new SaldoService(saldoRepository) {
            @Override
            protected YearMonth obterMesAnoAtual() {
                return YearMonth.of(2026, 12);
            }
        };

        Saldo salarioFixo = new Saldo("Salário", new BigDecimal("5000.00"), Mes.DEZEMBRO, 2026, true, true);
        Saldo valeFixo = new Saldo("Vale", new BigDecimal("800.00"), Mes.DEZEMBRO, 2026, true, true);
        Saldo valeEditadoJan = new Saldo("vale", new BigDecimal("950.00"), Mes.JANEIRO, 2027, true, true);

        when(saldoRepository.findByMesAndAnoAndUsuarioId(Mes.DEZEMBRO, 2026, 1L))
                .thenReturn(List.of(salarioFixo, valeFixo));
        when(saldoRepository.findByMesAndAnoAndUsuarioId(Mes.JANEIRO, 2027, 1L))
                .thenReturn(List.of(valeEditadoJan));

        List<SaldoResponseDTO> previas = serviceFixo.listarPreviasReceitasMes(Mes.JANEIRO, 2027);

        assertThat(previas).hasSize(1);
        assertThat(previas.getFirst().descricao()).isEqualTo("Salário");
        assertThat(previas.getFirst().valor()).isEqualByComparingTo("5000.00");
        assertThat(previas.getFirst().isFixa()).isTrue();
    }

    @Test
    @DisplayName("Deve permitir parcelar uma receita única já cadastrada ao editar")
    @SuppressWarnings("unchecked")
    void deveConverterReceitaExistenteEmParcelasAoEditar() {
        Saldo existente = new Saldo("Dívida Joice", new BigDecimal("435.00"), Mes.DEZEMBRO, 2026, false, false);
        existente.setUsuario(usuarioPadrao);
        SaldoRequestDTO dto = new SaldoRequestDTO(
                "Dívida Joice",
                new BigDecimal("435.00"),
                Mes.DEZEMBRO,
                2026,
                false,
                false,
                3
        );
        when(saldoRepository.findByIdAndUsuarioId(10L, 1L)).thenReturn(Optional.of(existente));
        when(saldoRepository.save(any(Saldo.class))).thenAnswer(inv -> inv.getArgument(0));
        when(saldoRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        SaldoResponseDTO primeira = saldoService.atualizarSaldos(10L, dto);

        assertThat(primeira.parcelaAtual()).isEqualTo(1);
        assertThat(primeira.totalParcelas()).isEqualTo(3);
        assertThat(primeira.grupoParcelamento()).isNotBlank();

        ArgumentCaptor<List<Saldo>> captor = ArgumentCaptor.forClass(List.class);
        verify(saldoRepository).saveAll(captor.capture());
        List<Saldo> futuras = captor.getValue();
        assertThat(futuras).hasSize(2);
        assertThat(futuras.get(0).getMes()).isEqualTo(Mes.JANEIRO);
        assertThat(futuras.get(0).getAno()).isEqualTo(2027);
        assertThat(futuras.get(0).getParcelaAtual()).isEqualTo(2);
        assertThat(futuras.get(1).getMes()).isEqualTo(Mes.FEVEREIRO);
        assertThat(futuras.get(1).getAno()).isEqualTo(2027);
        assertThat(futuras.get(1).getParcelaAtual()).isEqualTo(3);
        assertThat(futuras).allSatisfy(p -> {
            assertThat(p.getGrupoParcelamento()).isEqualTo(primeira.grupoParcelamento());
            assertThat(p.getIsRecebida()).isFalse();
        });
    }
}

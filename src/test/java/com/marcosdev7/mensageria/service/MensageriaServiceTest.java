package com.marcosdev7.mensageria.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.investimentos.domain.EstrategiaCarteira;
import com.marcosdev7.investimentos.dto.AtivoMercadoDTO;
import com.marcosdev7.investimentos.dto.IndicadoresMercadoDTO;
import com.marcosdev7.investimentos.repository.EstrategiaCarteiraRepository;
import com.marcosdev7.investimentos.service.MercadoDadosService;
import com.marcosdev7.mensageria.domain.MensageriaVinculo;
import com.marcosdev7.mensageria.repository.MensageriaVinculoRepository;
import com.marcosdev7.planejador.domain.OrcamentoCategoria;
import com.marcosdev7.planejador.repository.OrcamentoCategoriaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MensageriaServiceTest {

    @Mock
    private MensageriaVinculoRepository vinculoRepository;
    @Mock
    private DespesaRepository despesaRepository;
    @Mock
    private SaldoRepository saldoRepository;
    @Mock
    private OrcamentoCategoriaRepository orcamentoRepository;
    @Mock
    private TelegramCanalMensageria telegramCanal;
    @Mock
    private WhatsAppBridgeCanalMensageria whatsAppBridge;
    @Mock
    private MercadoDadosService mercadoDadosService;
    @Mock
    private EstrategiaCarteiraRepository estrategiaRepository;

    @InjectMocks
    private MensageriaService mensageriaService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Fail-closed: deve rejeitar webhook Telegram com segredo inválido")
    void deveRejeitarWebhookTelegramInvalido() {
        when(telegramCanal.isHabilitado()).thenReturn(true);
        ReflectionTestUtils.setField(mensageriaService, "telegramWebhookSecret", "segredo-tg");

        assertThatThrownBy(() -> mensageriaService.processarWebhookTelegram("{\"message\":{}}", "errado"))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    @DisplayName("Deve vincular chat, dar baixa em despesa própria e lançar gasto via comando")
    void deveVincularDarBaixaELancarGasto() {
        Usuario dono = new Usuario(1L, "Marcos", "marcos@email.com", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(dono, null, dono.getAuthorities())
        );

        MensageriaVinculo vinculo = new MensageriaVinculo(dono);
        vinculo.prepararCodigoVinculacao("ABC123");
        when(vinculoRepository.findByCodigoVinculacao("ABC123")).thenReturn(Optional.of(vinculo));

        String respVincular = mensageriaService.processarComandoTexto("TELEGRAM", "99999", "/vincular ABC123");
        assertThat(respVincular).contains("vinculada com sucesso");
        assertThat(vinculo.getAtivo()).isTrue();
        assertThat(vinculo.getChatId()).isEqualTo("99999");

        when(vinculoRepository.findByCanalAndChatIdAndAtivoTrue("TELEGRAM", "99999")).thenReturn(Optional.of(vinculo));
        Despesa energia = new Despesa("Energia", Mes.DEZEMBRO, 2026, new BigDecimal("180.00"), false, LocalDate.now(), "Moradia");
        when(despesaRepository.findByIdAndUsuarioId(42L, 1L)).thenReturn(Optional.of(energia));

        String respPagar = mensageriaService.processarComandoTexto("TELEGRAM", "99999", "/pagar 42");
        assertThat(respPagar).contains("marcada como PAGA");
        assertThat(energia.getIsPaga()).isTrue();

        when(despesaRepository.save(any(Despesa.class))).thenAnswer(inv -> inv.getArgument(0));
        String respGastei = mensageriaService.processarComandoTexto("TELEGRAM", "99999", "/gastei 45,90 Mercado");
        assertThat(respGastei).contains("Gasto lançado");
        ArgumentCaptor<Despesa> captor = ArgumentCaptor.forClass(Despesa.class);
        verify(despesaRepository, atLeastOnce()).save(captor.capture());
        assertThat(captor.getValue().getValor()).isEqualByComparingTo("45.90");
        assertThat(captor.getValue().getIsPaga()).isTrue();

        ReflectionTestUtils.setField(mensageriaService, "saldoRepository", saldoRepository);
        ReflectionTestUtils.setField(mensageriaService, "orcamentoRepository", orcamentoRepository);
        when(saldoRepository.save(any(Saldo.class))).thenAnswer(inv -> inv.getArgument(0));
        String respRecebi = mensageriaService.processarComandoTexto("TELEGRAM", "99999", "/recebi 1500 Freelance");
        assertThat(respRecebi).contains("Receita lançada");

        when(orcamentoRepository.findByUsuarioIdAndMesAndAnoOrderByCategoriaAsc(eq(1L), any(), anyInt()))
                .thenReturn(java.util.List.of(new OrcamentoCategoria(dono, "Moradia", Mes.DEZEMBRO, 2026, new BigDecimal("100.00"))));
        when(despesaRepository.findByMesAndAnoAndUsuarioId(any(), anyInt(), eq(1L)))
                .thenReturn(java.util.List.of(energia));
        String respResumo = mensageriaService.processarComandoTexto("TELEGRAM", "99999", "/resumo");
        assertThat(respResumo).contains("Sobra livre prevista");
        assertThat(respResumo).contains("ESTOURADO");

        // Valor acima do limite deve ser rejeitado com mensagem amigável
        String respValorExtremo = mensageriaService.processarComandoTexto("TELEGRAM", "99999", "/gastei 999999999999 Teste");
        assertThat(respValorExtremo).contains("valor válido");

        // Código de vinculação expirado deve ser rejeitado
        MensageriaVinculo expVinculo = new MensageriaVinculo(dono);
        expVinculo.prepararCodigoVinculacao("EXP999", java.time.LocalDateTime.now().minusMinutes(1));
        when(vinculoRepository.findByCodigoVinculacao("EXP999")).thenReturn(Optional.of(expVinculo));
        String respExp = mensageriaService.processarComandoTexto("TELEGRAM", "88888", "/vincular EXP999");
        assertThat(respExp).contains("expirado");

        // Notificação Pluggy deve ir apenas para pluggyAllowedEmail, não para outro usuário PRO
        Usuario outroPro = new Usuario(2L, "Outro PRO", "outropro@email.com", "hash");
        outroPro.alterarPlano("PRO");
        MensageriaVinculo vinculoOutro = new MensageriaVinculo(outroPro);
        vinculoOutro.vincularChat("TELEGRAM", "77777");
        ReflectionTestUtils.setField(mensageriaService, "pluggyAllowedEmail", "dono@email.com");
        when(telegramCanal.isHabilitado()).thenReturn(true);
        when(vinculoRepository.findByAtivoTrueAndNotificarVencimentosTrue()).thenReturn(java.util.List.of(vinculoOutro));

        mensageriaService.notificarEventoPluggy("Nubank", "item/updated");
        verify(telegramCanal, never()).enviarMensagem(eq("77777"), anyString());
    }

    @Test
    @DisplayName("Deve responder /comprar e disparar alerta pró-ativo de compra Barsi/Buffett no Telegram sem duplicar no mesmo dia")
    void deveAlertarOportunidadesDeCompraNoTelegram() {
        Usuario pro = new Usuario(10L, "Marcos", "marcos@email.com", "hash");
        pro.alterarPlano("PRO");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(pro, null, pro.getAuthorities())
        );

        MensageriaVinculo vinculo = new MensageriaVinculo(pro);
        vinculo.vincularChat("TELEGRAM", "55555");

        EstrategiaCarteira estrategia = new EstrategiaCarteira(10L);
        estrategia.aplicarPerfil(null, "BBAS3");

        AtivoMercadoDTO bbas3 = new AtivoMercadoDTO(
                "BBAS3", "Ações BR", new BigDecimal("24.00"), new BigDecimal("-17.2"),
                new BigDecimal("8.75"), new BigDecimal("35.00"), new BigDecimal("31.4"),
                "Bancos (BESST)", "COMPRA FORTE", "Abaixo do Preço Teto Barsi e com desconto 52s",
                "Div. 12m: R$ 2.10"
        );

        ReflectionTestUtils.setField(mensageriaService, "mercadoDadosService", mercadoDadosService);
        ReflectionTestUtils.setField(mensageriaService, "estrategiaRepository", estrategiaRepository);

        when(estrategiaRepository.findByUsuarioId(10L)).thenReturn(Optional.of(estrategia));
        when(mercadoDadosService.obterIndicadoresBcb()).thenReturn(
                new IndicadoresMercadoDTO(new BigDecimal("14.25"), new BigDecimal("14.15"), new BigDecimal("0.42"), null)
        );
        when(mercadoDadosService.obterRadarMercado(anyList())).thenReturn(java.util.List.of(bbas3));
        when(vinculoRepository.findByCanalAndChatIdAndAtivoTrue("TELEGRAM", "55555")).thenReturn(Optional.of(vinculo));
        when(vinculoRepository.findByUsuarioId(10L)).thenReturn(Optional.of(vinculo));
        when(vinculoRepository.findByAtivoTrueAndNotificarVencimentosTrue()).thenReturn(java.util.List.of(vinculo));
        when(telegramCanal.isHabilitado()).thenReturn(true);
        when(telegramCanal.enviarMensagem(eq("55555"), anyString())).thenReturn(true);

        String respCmd = mensageriaService.processarComandoTexto("TELEGRAM", "55555", "/comprar");
        assertThat(respCmd).contains("COMPRA FORTE").contains("BBAS3").contains("Teto Barsi");

        boolean enviadoAgora = mensageriaService.enviarAlertaOportunidadesUsuarioAtual();
        assertThat(enviadoAgora).isTrue();
        verify(telegramCanal, times(1)).enviarMensagem(eq("55555"), contains("BBAS3"));

        // Rotina agendada do pregão envia apenas 1x por dia por ativo
        mensageriaService.enviarAlertasPregaoOportunidadesCompra();
        mensageriaService.enviarAlertasPregaoOportunidadesCompra();
        verify(telegramCanal, times(2)).enviarMensagem(eq("55555"), contains("BBAS3"));
    }
}

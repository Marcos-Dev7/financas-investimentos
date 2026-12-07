package com.marcosdev7.openfinance.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.marcosdev7.openfinance.dto.OpenFinanceStatusDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceVisaoDTO;
import com.marcosdev7.openfinance.exception.PluggyIntegrationException;
import com.marcosdev7.planejador.dto.ItemImportadoPreviewDTO;
import com.marcosdev7.planejador.repository.TransacaoImportadaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PluggyOpenFinanceServiceTest {

    @Mock
    private TransacaoImportadaRepository transacaoImportadaRepository;

    @InjectMocks
    private PluggyOpenFinanceService service;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Fail-closed: deve ocultar e bloquear Open Finance para usuário não autorizado")
    void deveBloquearUsuarioNaoAutorizado() {
        ReflectionTestUtils.setField(service, "pluggyClientId", "client-id");
        ReflectionTestUtils.setField(service, "pluggyClientSecret", "client-secret");
        ReflectionTestUtils.setField(service, "pluggyAllowedEmail", "dono@financialfamily.com.br");
        ReflectionTestUtils.setField(service, "pluggyItemIdsRaw", "11111111-1111-1111-1111-111111111111");

        Usuario outro = new Usuario(2L, "Visitante", "outro@email.com", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(outro, null, outro.getAuthorities())
        );

        OpenFinanceStatusDTO status = service.obterStatus();
        assertThat(status.habilitado()).isFalse();
        assertThat(status.totalItensConfigurados()).isZero();

        assertThatThrownBy(() -> service.listarContasConectadas())
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.buscarTransacoesPreview("11111111-1111-1111-1111-111111111111", null, null))
                .isInstanceOf(AccessDeniedException.class);

        // Outro usuário PRO diferente de pluggyAllowedEmail também deve ser bloqueado (isolamento multi-tenant)
        Usuario outroPro = new Usuario(3L, "Outro Pro", "outro-pro@email.com", "hash");
        outroPro.alterarPlano("PRO");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(outroPro, null, outroPro.getAuthorities())
        );

        assertThat(service.obterStatus().habilitado()).isFalse();
        assertThatThrownBy(() -> service.obterVisaoCompleta())
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("Deve habilitar status apenas para o e-mail autorizado com e-mail verificado e validar UUID")
    void deveHabilitarApenasParaDonoAutorizado() {
        ReflectionTestUtils.setField(service, "pluggyClientId", "client-id");
        ReflectionTestUtils.setField(service, "pluggyClientSecret", "client-secret");
        ReflectionTestUtils.setField(service, "pluggyAllowedEmail", "dono@financialfamily.com.br");
        ReflectionTestUtils.setField(service, "pluggyItemIdsRaw", "11111111-1111-1111-1111-111111111111,invalido");

        Usuario dono = new Usuario(1L, "Marcos", "DONO@financialfamily.com.br", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(dono, null, dono.getAuthorities())
        );

        OpenFinanceStatusDTO status = service.obterStatus();
        assertThat(status.habilitado()).isTrue();
        assertThat(status.totalItensConfigurados()).isEqualTo(1);

        assertThatThrownBy(() -> service.buscarTransacoesPreview("https://evil.site/ssrf", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("inválido");
    }

    @Test
    @DisplayName("Deve isolar erro parcial entre conexões e carregar contas, cartões e investimentos")
    void deveIsolarErroPorConexaoERetornarVisaoCompleta() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String itemOk = "11111111-1111-1111-1111-111111111111";
        String itemErro = "22222222-2222-2222-2222-222222222222";
        String accBanco = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
        String accCartao = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";

        PluggyOpenFinanceService spy = new PluggyOpenFinanceService(transacaoImportadaRepository) {
            @Override
            protected synchronized String obterApiKeyPluggy() {
                return "fake-key";
            }

            @Override
            protected JsonNode executarGetPluggy(String pathRelativo, String apiKey) {
                try {
                    if (pathRelativo.equals("/items/" + itemOk)) {
                        return mapper.readTree("{\"status\":\"UPDATED\",\"executionStatus\":\"SUCCESS\",\"lastUpdatedAt\":\"2026-12-03T01:00:00Z\",\"connector\":{\"name\":\"Nubank\"}}");
                    }
                    if (pathRelativo.equals("/accounts?itemId=" + itemOk)) {
                        return mapper.readTree("{\"results\":[{\"id\":\"" + accBanco + "\",\"name\":\"NuConta\",\"type\":\"BANK\",\"subtype\":\"CHECKING_ACCOUNT\",\"balance\":1500.50},{\"id\":\"" + accCartao + "\",\"marketingName\":\"Roxinho\",\"type\":\"CREDIT\",\"subtype\":\"CREDIT_CARD\",\"balance\":-420.00,\"creditData\":{\"creditLimit\":5000.00,\"availableCreditLimit\":4580.00}}]}");
                    }
                    if (pathRelativo.equals("/investments?itemId=" + itemOk)) {
                        return mapper.readTree("{\"results\":[{\"id\":\"inv-1\",\"name\":\"Caixinha RDB\",\"type\":\"FIXED_INCOME\",\"subtype\":\"CDB\",\"balance\":3000.00,\"amountProfit\":120.40,\"annualRate\":10.65},{\"id\":\"inv-2\",\"code\":\"MXRF11\",\"name\":\"Maxi Renda\",\"type\":\"EQUITY\",\"subtype\":\"REAL_ESTATE_FUND\",\"balance\":962.50}]}");
                    }
                    if (pathRelativo.equals("/items/" + itemErro)) {
                        return mapper.readTree("{\"status\":\"LOGIN_ERROR\",\"connector\":{\"name\":\"Banco Inter\"}}");
                    }
                    if (pathRelativo.equals("/accounts?itemId=" + itemErro)) {
                        throw new PluggyIntegrationException("Provedor Open Finance recusou a consulta (status 400).");
                    }
                    return mapper.readTree("{\"results\":[]}");
                } catch (PluggyIntegrationException e) {
                    throw e;
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        };

        ReflectionTestUtils.setField(spy, "pluggyClientId", "cid");
        ReflectionTestUtils.setField(spy, "pluggyClientSecret", "csec");
        ReflectionTestUtils.setField(spy, "pluggyAllowedEmail", "dono@financialfamily.com.br");
        ReflectionTestUtils.setField(spy, "pluggyItemIdsRaw", itemOk + "," + itemErro);

        Usuario dono = new Usuario(1L, "Marcos", "dono@financialfamily.com.br", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(dono, null, dono.getAuthorities())
        );

        OpenFinanceVisaoDTO visao = spy.obterVisaoCompleta();

        assertThat(visao.conexoes()).hasSize(2);
        assertThat(visao.conexoes().get(0).instituicao()).isEqualTo("Nubank");
        assertThat(visao.conexoes().get(0).status()).isEqualTo("UPDATED");
        assertThat(visao.conexoes().get(1).instituicao()).isEqualTo("Banco Inter");
        assertThat(visao.conexoes().get(1).status()).isEqualTo("ERRO");
        assertThat(visao.contas()).hasSize(2);
        assertThat(visao.investimentos()).hasSize(2);
        assertThat(visao.investimentos().get(1).nome()).isEqualTo("MXRF11 · Maxi Renda");
        assertThat(visao.totalSaldoContas()).isEqualByComparingTo("1500.50");
        assertThat(visao.totalFaturaCartoes()).isEqualByComparingTo("420.00");
        assertThat(visao.totalLimiteDisponivel()).isEqualByComparingTo("4580.00");
        assertThat(visao.totalInvestido()).isEqualByComparingTo("3962.50");
    }

    @Test
    @DisplayName("Deve consultar /v2/transactions com dateFrom/dateTo, paginação cursor next e parcelas de cartão")
    void deveConsultarTransactionsV2ComPaginacaoEParcelas() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String itemOk = "11111111-1111-1111-1111-111111111111";
        String accCartao = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";

        PluggyOpenFinanceService spy = new PluggyOpenFinanceService(transacaoImportadaRepository) {
            @Override
            protected synchronized String obterApiKeyPluggy() {
                return "fake-key";
            }

            @Override
            protected JsonNode executarGetPluggy(String pathRelativo, String apiKey) {
                try {
                    if (pathRelativo.equals("/accounts?itemId=" + itemOk)) {
                        return mapper.readTree("{\"results\":[{\"id\":\"" + accCartao + "\",\"name\":\"Cartao\",\"type\":\"CREDIT\",\"balance\":0}]}");
                    }
                    if (pathRelativo.startsWith("/v2/transactions?") && !pathRelativo.contains("after=")) {
                        return mapper.readTree("{\"results\":[{\"id\":\"tx-1\",\"description\":\"Amazon\",\"amount\":-150.00,\"date\":\"2026-12-01T10:00:00Z\",\"type\":\"DEBIT\",\"category\":\"Shopping\",\"creditCardMetadata\":{\"installmentNumber\":2,\"totalInstallments\":6}}],\"next\":\"?accountId=" + accCartao + "&after=cur1\"}");
                    }
                    if (pathRelativo.contains("after=cur1")) {
                        return mapper.readTree("{\"results\":[{\"id\":\"tx-2\",\"description\":\"Estorno Loja\",\"amount\":80.00,\"date\":\"2026-12-02\",\"type\":\"CREDIT\"}],\"next\":null}");
                    }
                    return mapper.readTree("{\"results\":[]}");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        };

        ReflectionTestUtils.setField(spy, "pluggyClientId", "cid");
        ReflectionTestUtils.setField(spy, "pluggyClientSecret", "csec");
        ReflectionTestUtils.setField(spy, "pluggyAllowedEmail", "dono@financialfamily.com.br");
        ReflectionTestUtils.setField(spy, "pluggyItemIdsRaw", itemOk);

        Usuario dono = new Usuario(1L, "Marcos", "dono@financialfamily.com.br", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(dono, null, dono.getAuthorities())
        );

        when(transacaoImportadaRepository.findExistingExternalIds(eq(1L), eq("PLUGGY"), anyList()))
                .thenReturn(Set.of("tx-2"));

        List<ItemImportadoPreviewDTO> txs = spy.buscarTransacoesPreview(
                accCartao,
                LocalDate.of(2026, 11, 15),
                LocalDate.of(2026, 12, 3)
        );

        assertThat(txs).hasSize(2);
        assertThat(txs.get(0).descricao()).isEqualTo("Amazon (2/6)");
        assertThat(txs.get(0).tipo()).isEqualTo("DESPESA");
        assertThat(txs.get(0).jaImportado()).isFalse();
        assertThat(txs.get(1).tipo()).isEqualTo("RECEITA");
        assertThat(txs.get(1).jaImportado()).isTrue();
    }

    @Test
    @DisplayName("Deve resolver nome real da instituição quando conector vier como MeuPluggy e validar webhook fail-closed")
    void deveResolverBancoRealQuandoConectorForMeuPluggyEValidarWebhook() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String itemNu = "11111111-1111-1111-1111-111111111111";
        String accNu = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";

        PluggyOpenFinanceService spy = new PluggyOpenFinanceService(transacaoImportadaRepository) {
            @Override
            protected synchronized String obterApiKeyPluggy() {
                return "fake-key";
            }

            @Override
            protected JsonNode executarGetPluggy(String pathRelativo, String apiKey) {
                try {
                    if (pathRelativo.equals("/items/" + itemNu)) {
                        return mapper.readTree("{\"status\":\"UPDATED\",\"connector\":{\"name\":\"MeuPluggy\"}}");
                    }
                    if (pathRelativo.equals("/accounts?itemId=" + itemNu)) {
                        return mapper.readTree("{\"results\":[{\"id\":\"" + accNu + "\",\"name\":\"Nu Pagamentos S.A.\",\"type\":\"BANK\",\"balance\":893.19}]}");
                    }
                    if (pathRelativo.equals("/investments?itemId=" + itemNu)) {
                        return mapper.readTree("{\"results\":[{\"id\":\"inv-1\",\"name\":\"Tesouro\",\"type\":\"TREASURY\",\"balance\":150.00},{\"id\":\"inv-0\",\"name\":\"MXRF12\",\"type\":\"STOCK\",\"balance\":0.00}]}");
                    }
                    return mapper.readTree("{\"results\":[]}");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        };

        ReflectionTestUtils.setField(spy, "pluggyClientId", "cid");
        ReflectionTestUtils.setField(spy, "pluggyClientSecret", "csec");
        ReflectionTestUtils.setField(spy, "pluggyAllowedEmail", "dono@financialfamily.com.br");
        ReflectionTestUtils.setField(spy, "pluggyItemIdsRaw", itemNu);
        ReflectionTestUtils.setField(spy, "pluggyWebhookSecret", "segredo-super-forte");

        Usuario dono = new Usuario(1L, "Marcos", "dono@financialfamily.com.br", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(dono, null, dono.getAuthorities())
        );

        OpenFinanceVisaoDTO visao = spy.obterVisaoCompleta();
        assertThat(visao.conexoes().getFirst().instituicao()).isEqualTo("Nubank");
        assertThat(visao.contas().getFirst().instituicao()).isEqualTo("Nubank");
        assertThat(visao.investimentos().get(0).saldo()).isEqualByComparingTo("150.00");
        assertThat(visao.investimentos().get(1).saldo()).isEqualByComparingTo("0.00");

        // Webhook: segredo inválido é recusado
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> spy.processarWebhook("{\"event\":\"transactions/created\",\"itemId\":\"" + itemNu + "\"}", "errado", null))
                .isInstanceOf(BadCredentialsException.class);

        // Webhook: segredo válido + evento repetido idempotente
        String payload = "{\"event\":\"transactions/created\",\"eventId\":\"evt-1\",\"clientId\":\"cid\",\"itemId\":\"" + itemNu + "\"}";
        spy.processarWebhook(payload, "segredo-super-forte", null);
        spy.processarWebhook(payload, "segredo-super-forte", null);

        assertThat(spy.listarUltimosWebhooks()).hasSize(1);
        assertThat(spy.listarUltimosWebhooks().getFirst().evento()).isEqualTo("transactions/created");
        assertThat(spy.listarUltimosWebhooks().getFirst().instituicao()).isEqualTo("Nubank");
    }

    @Test
    @DisplayName("Deve usar cache de 5 minutos na visão Pluggy e invalidar automaticamente ao receber webhook")
    void deveUsarCacheNaVisaoEInvalidarComWebhook() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String itemNu = "11111111-1111-1111-1111-111111111111";
        java.util.concurrent.atomic.AtomicInteger chamadasApi = new java.util.concurrent.atomic.AtomicInteger(0);

        PluggyOpenFinanceService spy = new PluggyOpenFinanceService(transacaoImportadaRepository) {
            @Override
            protected synchronized String obterApiKeyPluggy() {
                return "fake-key";
            }

            @Override
            protected JsonNode executarGetPluggy(String pathRelativo, String apiKey) {
                chamadasApi.incrementAndGet();
                try {
                    if (pathRelativo.equals("/items/" + itemNu)) {
                        return mapper.readTree("{\"status\":\"UPDATED\",\"connector\":{\"name\":\"Nubank\"}}");
                    }
                    if (pathRelativo.equals("/accounts?itemId=" + itemNu)) {
                        return mapper.readTree("{\"results\":[]}");
                    }
                    return mapper.readTree("{\"results\":[]}");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        };

        ReflectionTestUtils.setField(spy, "pluggyClientId", "cid");
        ReflectionTestUtils.setField(spy, "pluggyClientSecret", "csec");
        ReflectionTestUtils.setField(spy, "pluggyAllowedEmail", "dono@financialfamily.com.br");
        ReflectionTestUtils.setField(spy, "pluggyItemIdsRaw", itemNu);
        ReflectionTestUtils.setField(spy, "pluggyWebhookSecret", "segredo-super-forte");

        Usuario dono = new Usuario(1L, "Marcos", "dono@financialfamily.com.br", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(dono, null, dono.getAuthorities())
        );

        spy.obterVisaoCompleta();
        int aposPrimeira = chamadasApi.get();
        spy.obterVisaoCompleta();
        assertThat(chamadasApi.get()).isEqualTo(aposPrimeira);

        spy.processarWebhook("{\"event\":\"item/updated\",\"eventId\":\"evt-cache-1\",\"clientId\":\"cid\",\"itemId\":\"" + itemNu + "\"}", "segredo-super-forte", null);
        spy.obterVisaoCompleta();
        assertThat(chamadasApi.get()).isGreaterThan(aposPrimeira);
    }
}

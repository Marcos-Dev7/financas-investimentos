package com.marcosdev7.mensageria.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import com.marcosdev7.mensageria.dto.MensageriaStatusDTO;
import com.marcosdev7.mensageria.repository.MensageriaVinculoRepository;
import com.marcosdev7.planejador.domain.OrcamentoCategoria;
import com.marcosdev7.planejador.repository.OrcamentoCategoriaRepository;
import com.marcosdev7.planejador.service.ExtratoImportadorService;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class MensageriaService {

    private static final String ALFABETO_CODIGO = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ZoneId ZONA_BR = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATA_BR_CURTA = DateTimeFormatter.ofPattern("dd/MM");
    private static final Pattern GASTEI_PATTERN = Pattern.compile("^(?:/gastei|gastei)\\s+(?:R\\$\\s*)?([0-9]+(?:[.,][0-9]{1,2})?)\\s+(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern RECEBI_PATTERN = Pattern.compile("^(?:/recebi|recebi)\\s+(?:R\\$\\s*)?([0-9]+(?:[.,][0-9]{1,2})?)\\s+(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PAGAR_PATTERN = Pattern.compile("^(?:/pagar|pagar)\\s+#?(\\d+)$", Pattern.CASE_INSENSITIVE);

    private final MensageriaVinculoRepository vinculoRepository;
    private final DespesaRepository despesaRepository;
    private final TelegramCanalMensageria telegramCanal;
    private final WhatsAppBridgeCanalMensageria whatsAppBridge;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private SaldoRepository saldoRepository;

    @Autowired(required = false)
    private OrcamentoCategoriaRepository orcamentoRepository;

    @Autowired(required = false)
    private EstrategiaCarteiraRepository estrategiaRepository;

    @Autowired(required = false)
    private MercadoDadosService mercadoDadosService;

    @Value("${app.pluggy.allowed-email:}")
    private String pluggyAllowedEmail;

    @Value("${app.telegram.bot-username:}")
    private String telegramBotUsername;

    @Value("${app.telegram.webhook-secret:}")
    private String telegramWebhookSecret;

    @Value("${app.whatsapp.webhook-secret:}")
    private String whatsappWebhookSecret;

    private final Map<String, LocalDate> alertasCompraEnviadosPorDia = new ConcurrentHashMap<>();

    public MensageriaStatusDTO obterStatus() {
        Usuario usuario = exigirUsuarioAutenticado();
        MensageriaVinculo vinculo = vinculoRepository.findByUsuarioId(usuario.getId()).orElse(null);
        return new MensageriaStatusDTO(
                telegramCanal.isHabilitado(),
                whatsAppBridge.isHabilitado(),
                telegramBotUsername != null ? telegramBotUsername.trim() : "",
                vinculo != null && Boolean.TRUE.equals(vinculo.getAtivo()),
                vinculo != null ? vinculo.getCanal() : "TELEGRAM",
                vinculo == null || Boolean.TRUE.equals(vinculo.getNotificarVencimentos()),
                vinculo != null ? vinculo.getCodigoVinculacao() : null
        );
    }

    @Transactional
    public MensageriaStatusDTO gerarCodigoVinculacao(boolean notificarVencimentos) {
        Usuario usuario = exigirUsuarioAutenticado();
        MensageriaVinculo vinculo = vinculoRepository.findByUsuarioId(usuario.getId())
                .orElseGet(() -> new MensageriaVinculo(usuario));
        vinculo.alterarNotificacoes(notificarVencimentos);
        vinculo.prepararCodigoVinculacao(gerarCodigoSeguro());
        vinculoRepository.save(vinculo);
        return obterStatus();
    }

    @Transactional
    public void desvincular() {
        Usuario usuario = exigirUsuarioAutenticado();
        vinculoRepository.findByUsuarioId(usuario.getId()).ifPresent(v -> {
            v.desvincular();
            vinculoRepository.save(v);
        });
    }

    public boolean enviarMensagemTeste() {
        Usuario usuario = exigirUsuarioAutenticado();
        MensageriaVinculo vinculo = vinculoRepository.findByUsuarioId(usuario.getId())
                .filter(v -> Boolean.TRUE.equals(v.getAtivo()) && v.getChatId() != null)
                .orElseThrow(() -> new IllegalStateException("Vincule seu Telegram primeiro usando /vincular CODIGO."));
        return enviarPeloCanal(vinculo.getCanal(), vinculo.getChatId(),
                "FinancialFamily conectado! Você receberá alertas de contas a vencer às 08h e pode usar /contas, /pagar ID ou /gastei 45,90 Mercado.");
    }

    @Transactional
    public String processarWebhookTelegram(String rawBody, String secretHeader) {
        if (!telegramCanal.isHabilitado() || telegramWebhookSecret == null || telegramWebhookSecret.isBlank()) {
            throw new AccessDeniedException("Webhook Telegram não configurado no servidor.");
        }
        byte[] esperado = telegramWebhookSecret.trim().getBytes(StandardCharsets.UTF_8);
        byte[] recebido = secretHeader != null ? secretHeader.trim().getBytes(StandardCharsets.UTF_8) : new byte[0];
        if (!MessageDigest.isEqual(esperado, recebido)) {
            throw new BadCredentialsException("Token de webhook Telegram inválido.");
        }
        if (rawBody == null || rawBody.isBlank()) {
            return "ok";
        }
        try {
            JsonNode root = objectMapper.readTree(rawBody);
            JsonNode msg = root.path("message");
            if (msg.isMissingNode() || msg.isNull()) {
                return "ok";
            }
            String chatId = msg.path("chat").path("id").asText("").trim();
            String texto = msg.path("text").asText("").trim();
            if (chatId.isBlank() || texto.isBlank()) {
                return "ok";
            }
            String resposta = processarComandoTexto("TELEGRAM", chatId, texto);
            if (resposta != null && !resposta.isBlank()) {
                telegramCanal.enviarMensagem(chatId, resposta);
            }
            return "ok";
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Payload Telegram ignorado: {}", e.getMessage());
            return "ok";
        }
    }

    public void validarWebhookWhatsAppBridge(String secretHeader) {
        if (!whatsAppBridge.isHabilitado() || whatsappWebhookSecret == null || whatsappWebhookSecret.isBlank()) {
            throw new AccessDeniedException("Ponte WhatsApp Cloud API não configurada no servidor.");
        }
        byte[] esperado = whatsappWebhookSecret.trim().getBytes(StandardCharsets.UTF_8);
        byte[] recebido = secretHeader != null ? secretHeader.trim().getBytes(StandardCharsets.UTF_8) : new byte[0];
        if (!MessageDigest.isEqual(esperado, recebido)) {
            throw new BadCredentialsException("Segredo de webhook WhatsApp inválido.");
        }
    }

    @Transactional
    protected String processarComandoTexto(String canal, String chatId, String texto) {
        String cmd = texto.trim();
        String upper = cmd.toUpperCase(Locale.ROOT);

        if (upper.startsWith("/START")) {
            return "Olá! Para conectar sua conta FinancialFamily, gere um código em Minha Conta > Alertas no Celular e envie: /vincular SEU_CODIGO";
        }

        if (upper.startsWith("/VINCULAR ") || upper.startsWith("VINCULAR ")) {
            String codigo = cmd.substring(cmd.indexOf(' ') + 1).trim().toUpperCase(Locale.ROOT);
            MensageriaVinculo vinculo = vinculoRepository.findByCodigoVinculacao(codigo).orElse(null);
            if (vinculo == null || vinculo.codigoVinculacaoExpirado()) {
                if (vinculo != null) {
                    vinculo.prepararCodigoVinculacao(null, null);
                    vinculoRepository.save(vinculo);
                }
                return "Código inválido ou expirado. Gere um novo código no painel do FinancialFamily.";
            }
            List<MensageriaVinculo> existentesNoChat = vinculoRepository.findAllByCanalAndChatIdAndAtivoTrue(canal, chatId);
            if (existentesNoChat != null) {
                for (MensageriaVinculo outro : existentesNoChat) {
                    if (!outro.getId().equals(vinculo.getId())) {
                        outro.desvincular();
                        vinculoRepository.save(outro);
                    }
                }
            }
            vinculo.vincularChat(canal, chatId);
            vinculoRepository.save(vinculo);
            return "Conta vinculada com sucesso (" + vinculo.getUsuario().getNome() + ")! Comandos: /contas, /pagar ID, /gastei 45,90 Mercado.";
        }

        MensageriaVinculo vinculo = vinculoRepository.findByCanalAndChatIdAndAtivoTrue(canal, chatId).orElse(null);
        if (vinculo == null) {
            return "Chat não vinculado. Gere um código no FinancialFamily e envie: /vincular CODIGO";
        }
        Usuario usuario = vinculo.getUsuario();

        if (upper.equals("/AJUDA") || upper.equals("AJUDA")) {
            return "Comandos FinancialFamily:\n"
                    + "• /resumo — sobra livre do mês e tetos de orçamento\n"
                    + "• /contas — lista despesas pendentes do mês\n"
                    + "• /pagar 123 — dá baixa na despesa #123\n"
                    + "• /gastei 45,90 Mercado — lança despesa paga hoje\n"
                    + "• /recebi 1500 Freelance — lança receita recebida hoje\n"
                    + "• /oportunidades — sinais de compra Barsi/Buffett/Tesouro (PRO)";
        }

        if (upper.equals("/RESUMO") || upper.equals("RESUMO")) {
            return montarResumoMesTexto(usuario);
        }

        if (upper.equals("/INVESTIMENTOS") || upper.equals("INVESTIMENTOS")
                || upper.equals("/MERCADO") || upper.equals("MERCADO")
                || upper.equals("/OPORTUNIDADES") || upper.equals("OPORTUNIDADES")
                || upper.equals("/COMPRAR") || upper.equals("COMPRAR")) {
            return montarResumoMercadoProTexto(usuario);
        }

        if (upper.equals("/CONTAS") || upper.equals("CONTAS")) {
            LocalDate hoje = LocalDate.now(ZONA_BR);
            Mes mesAtual = Mes.values()[hoje.getMonthValue() - 1];
            List<Despesa> pendentes = despesaRepository.findByMesAndAnoAndUsuarioId(mesAtual, hoje.getYear(), usuario.getId())
                    .stream()
                    .filter(d -> !Boolean.TRUE.equals(d.getIsPaga()))
                    .limit(12)
                    .toList();
            if (pendentes.isEmpty()) {
                return "Nenhuma despesa pendente neste mês (" + mesAtual.name() + "/" + hoje.getYear() + ")!";
            }
            StringBuilder sb = new StringBuilder("Contas pendentes de ").append(mesAtual.name()).append(":\n");
            for (Despesa d : pendentes) {
                String venc = d.getDataVencimento() != null ? d.getDataVencimento().format(DATA_BR_CURTA) : "--/--";
                sb.append("• #").append(d.getId()).append(" ")
                        .append(d.getDescricao()).append(" — R$ ").append(formatBr(d.getValor()))
                        .append(" (venc. ").append(venc).append(")\n");
            }
            sb.append("\nPara dar baixa, envie: /pagar ID");
            return sb.toString();
        }

        Matcher mPagar = PAGAR_PATTERN.matcher(cmd);
        if (mPagar.matches()) {
            Long idDespesa = Long.parseLong(mPagar.group(1));
            Despesa despesa = despesaRepository.findByIdAndUsuarioId(idDespesa, usuario.getId()).orElse(null);
            if (despesa == null) {
                return "Despesa #" + idDespesa + " não encontrada na sua conta.";
            }
            if (Boolean.TRUE.equals(despesa.getIsPaga())) {
                return "A despesa #" + idDespesa + " (" + despesa.getDescricao() + ") já estava paga.";
            }
            despesa.pagar();
            despesaRepository.save(despesa);
            return "Baixa registrada! Despesa #" + idDespesa + " (" + despesa.getDescricao() + " - R$ " + formatBr(despesa.getValor()) + ") marcada como PAGA.";
        }

        Matcher mGastei = GASTEI_PATTERN.matcher(cmd);
        if (mGastei.matches()) {
            BigDecimal valor = new BigDecimal(mGastei.group(1).replace(",", "."));
            if (valor.compareTo(BigDecimal.ZERO) <= 0 || valor.compareTo(new BigDecimal("999999999.99")) > 0) {
                return "Informe um valor válido entre R$ 0,01 e R$ 999.999.999,99. Exemplo: /gastei 45,90 Mercado";
            }
            String desc = ExtratoImportadorService.sanitizarDescricao(mGastei.group(2));
            if (desc.length() < 3) desc = "Gasto " + desc;
            LocalDate hoje = LocalDate.now(ZONA_BR);
            Mes mesAtual = Mes.values()[hoje.getMonthValue() - 1];
            String cat = ExtratoImportadorService.categorizarAutomaticamente(desc);

            Despesa nova = new Despesa(desc, mesAtual, hoje.getYear(), valor, false, hoje, cat);
            nova.setUsuario(usuario);
            nova.pagar();
            despesaRepository.save(nova);
            return "Gasto lançado! #" + nova.getId() + " " + desc + " — R$ " + formatBr(valor) + " (" + cat + ", paga hoje).";
        }

        Matcher mRecebi = RECEBI_PATTERN.matcher(cmd);
        if (mRecebi.matches()) {
            if (saldoRepository == null) {
                return "Módulo de receitas indisponível no momento.";
            }
            BigDecimal valor = new BigDecimal(mRecebi.group(1).replace(",", "."));
            if (valor.compareTo(BigDecimal.ZERO) <= 0 || valor.compareTo(new BigDecimal("999999999.99")) > 0) {
                return "Informe um valor válido entre R$ 0,01 e R$ 999.999.999,99. Exemplo: /recebi 1500 Freelance";
            }
            String desc = ExtratoImportadorService.sanitizarDescricao(mRecebi.group(2));
            if (desc.length() < 3) desc = "Receita " + desc;
            LocalDate hoje = LocalDate.now(ZONA_BR);
            Mes mesAtual = Mes.values()[hoje.getMonthValue() - 1];

            Saldo nova = new Saldo(desc, valor, mesAtual, hoje.getYear(), false, true);
            nova.setUsuario(usuario);
            saldoRepository.save(nova);
            return "Receita lançada! #" + nova.getId() + " " + desc + " — R$ " + formatBr(valor) + " (" + mesAtual.name() + "/" + hoje.getYear() + ").";
        }

        return "Não entendi. Envie /ajuda para ver os comandos disponíveis.";
    }

    @Scheduled(cron = "0 0 8 * * *", zone = "America/Sao_Paulo")
    public void enviarAlertasDiariosVencimento() {
        List<MensageriaVinculo> ativos = vinculoRepository.findByAtivoTrueAndNotificarVencimentosTrue();
        if (ativos.isEmpty()) return;

        LocalDate hoje = LocalDate.now(ZONA_BR);
        LocalDate limite = hoje.plusDays(2);
        Mes mesAtual = Mes.values()[hoje.getMonthValue() - 1];

        for (MensageriaVinculo vinculo : ativos) {
            if (vinculo.getChatId() == null || vinculo.getUsuario() == null) continue;
            Usuario usuario = vinculo.getUsuario();
            StringBuilder sb = new StringBuilder();

            List<Despesa> vencendo = despesaRepository.findByMesAndAnoAndUsuarioId(mesAtual, hoje.getYear(), usuario.getId())
                    .stream()
                    .filter(d -> !Boolean.TRUE.equals(d.getIsPaga()) && d.getDataVencimento() != null
                            && !d.getDataVencimento().isAfter(limite))
                    .toList();
            if (!vencendo.isEmpty()) {
                sb.append("Contas vencendo até ").append(limite.format(DATA_BR_CURTA)).append(":\n");
                for (Despesa d : vencendo) {
                    sb.append("• #").append(d.getId()).append(" ").append(d.getDescricao())
                            .append(" — R$ ").append(formatBr(d.getValor()))
                            .append(" (").append(d.getDataVencimento().format(DATA_BR_CURTA)).append(")\n");
                }
                sb.append("Responda /pagar ID para dar baixa.\n\n");
            }

            List<String> alertasOrcamento = listarAlertasOrcamento(usuario.getId(), mesAtual, hoje.getYear());
            if (!alertasOrcamento.isEmpty()) {
                sb.append("Alertas de Orçamento:\n");
                alertasOrcamento.forEach(a -> sb.append("• ").append(a).append("\n"));
                sb.append("\n");
            }

            if (AuthService.isContaProEfetiva(usuario, pluggyAllowedEmail)) {
                List<String> opps = listarOportunidadesCompraPro(usuario.getId(), false);
                if (!opps.isEmpty()) {
                    sb.append("Radar de Compras (Barsi/Buffett/Tesouro • PRO):\n");
                    opps.forEach(o -> sb.append("• ").append(o).append("\n"));
                }
            }

            if (sb.length() > 0) {
                enviarPeloCanal(vinculo.getCanal(), vinculo.getChatId(), "FinancialFamily — Resumo do Dia:\n\n" + sb.toString().trim());
            }
        }
    }

    @Scheduled(cron = "0 0 11,15 * * MON-FRI", zone = "America/Sao_Paulo")
    public void enviarAlertasPregaoOportunidadesCompra() {
        if (!telegramCanal.isHabilitado() && !whatsAppBridge.isHabilitado()) {
            return;
        }
        List<MensageriaVinculo> ativos = vinculoRepository.findByAtivoTrueAndNotificarVencimentosTrue();
        if (ativos.isEmpty()) return;

        for (MensageriaVinculo vinculo : ativos) {
            if (vinculo.getChatId() == null || vinculo.getUsuario() == null) continue;
            Usuario usuario = vinculo.getUsuario();
            if (!AuthService.isContaProEfetiva(usuario, pluggyAllowedEmail)) continue;

            List<String> novidades = listarOportunidadesCompraPro(usuario.getId(), true);
            if (!novidades.isEmpty()) {
                StringBuilder sb = new StringBuilder("Alerta de Compra — FinancialFamily (Barsi + Buffett + ARCA):\n\n");
                novidades.forEach(o -> sb.append("• ").append(o).append("\n"));
                sb.append("\nConfira o plano de aporte completo na aba Investimentos.");
                enviarPeloCanal(vinculo.getCanal(), vinculo.getChatId(), sb.toString().trim());
            }
        }
    }

    public boolean enviarAlertaOportunidadesUsuarioAtual() {
        Usuario usuario = exigirUsuarioAutenticado();
        if (!AuthService.isContaProEfetiva(usuario, pluggyAllowedEmail)) {
            throw new AccessDeniedException("Alertas de compra disponíveis apenas para contas PRO.");
        }
        MensageriaVinculo vinculo = vinculoRepository.findByUsuarioId(usuario.getId())
                .filter(v -> Boolean.TRUE.equals(v.getAtivo()) && v.getChatId() != null)
                .orElseThrow(() -> new IllegalStateException("Vincule seu Telegram primeiro em Minha Conta > Alertas no Celular."));

        List<String> opps = listarOportunidadesCompraPro(usuario.getId(), false);
        String msg;
        if (opps.isEmpty()) {
            msg = "Radar de Compras (Barsi + Buffett + ARCA): nenhum ativo monitorado atingiu zona de desconto forte no momento.";
        } else {
            StringBuilder sb = new StringBuilder("Alerta de Oportunidades para Comprar Hoje:\n\n");
            opps.forEach(o -> sb.append("• ").append(o).append("\n"));
            msg = sb.toString().trim();
        }
        return enviarPeloCanal(vinculo.getCanal(), vinculo.getChatId(), msg);
    }

    public void notificarEventoPluggy(String instituicao, String evento) {
        if (!telegramCanal.isHabilitado() && !whatsAppBridge.isHabilitado()) {
            return;
        }
        List<MensageriaVinculo> ativos = vinculoRepository.findByAtivoTrueAndNotificarVencimentosTrue();
        for (MensageriaVinculo v : ativos) {
            if (v.getUsuario() != null && AuthService.isDonoOpenFinance(v.getUsuario(), pluggyAllowedEmail)) {
                String msg = "Open Finance (" + (instituicao != null ? instituicao : "Pluggy") + "): evento "
                        + (evento != null ? evento : "atualizado") + " recebido. Saldos e transações atualizados no FinancialFamily.";
                enviarPeloCanal(v.getCanal(), v.getChatId(), msg);
            }
        }
    }

    private String montarResumoMesTexto(Usuario usuario) {
        LocalDate hoje = LocalDate.now(ZONA_BR);
        Mes mes = Mes.values()[hoje.getMonthValue() - 1];
        int ano = hoje.getYear();

        List<Despesa> despesas = Optional.ofNullable(despesaRepository.findByMesAndAnoAndUsuarioId(mes, ano, usuario.getId())).orElse(List.of());
        BigDecimal totalBruto = despesas.stream().map(Despesa::getValor).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalPago = despesas.stream().filter(d -> Boolean.TRUE.equals(d.getIsPaga())).map(Despesa::getValor).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal receitaTotal = BigDecimal.ZERO;
        BigDecimal receitaRecebida = BigDecimal.ZERO;
        if (saldoRepository != null) {
            List<Saldo> saldos = Optional.ofNullable(saldoRepository.findByMesAndAnoAndUsuarioId(mes, ano, usuario.getId())).orElse(List.of());
            receitaTotal = saldos.stream().map(Saldo::getValor).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            receitaRecebida = saldos.stream().filter(s -> !Boolean.FALSE.equals(s.getIsRecebida())).map(Saldo::getValor).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal sobraPrevista = receitaTotal.subtract(totalBruto);
        BigDecimal emCaixa = receitaRecebida.subtract(totalPago);

        StringBuilder sb = new StringBuilder("Resumo ").append(mes.name()).append("/").append(ano).append(":\n");
        sb.append("• Receitas: R$ ").append(formatBr(receitaTotal)).append(" (recebidas: R$ ").append(formatBr(receitaRecebida)).append(")\n");
        sb.append("• Despesas: R$ ").append(formatBr(totalBruto)).append(" (pagas: R$ ").append(formatBr(totalPago)).append(")\n");
        sb.append("• Sobra livre prevista: R$ ").append(formatBr(sobraPrevista)).append("\n");
        sb.append("• Em caixa hoje: R$ ").append(formatBr(emCaixa));

        List<String> alertasOrc = listarAlertasOrcamento(usuario.getId(), mes, ano);
        if (!alertasOrc.isEmpty()) {
            sb.append("\n\nTetos de Orçamento:\n");
            alertasOrc.forEach(a -> sb.append("• ").append(a).append("\n"));
        }
        return sb.toString().trim();
    }

    private List<String> listarAlertasOrcamento(Long usuarioId, Mes mes, int ano) {
        if (orcamentoRepository == null) return List.of();
        List<OrcamentoCategoria> orcamentos = orcamentoRepository.findByUsuarioIdAndMesAndAnoOrderByCategoriaAsc(usuarioId, mes, ano);
        if (orcamentos == null || orcamentos.isEmpty()) return List.of();

        Map<String, BigDecimal> gastoPorCat = new HashMap<>();
        for (Despesa d : Optional.ofNullable(despesaRepository.findByMesAndAnoAndUsuarioId(mes, ano, usuarioId)).orElse(List.of())) {
            String cat = OrcamentoCategoria.normalizarCategoria(d.getCategoria() != null ? d.getCategoria() : "Outros");
            gastoPorCat.merge(cat, d.getValor() != null ? d.getValor() : BigDecimal.ZERO, BigDecimal::add);
        }

        List<String> alertas = new ArrayList<>();
        for (OrcamentoCategoria orc : orcamentos) {
            if (orc.getLimiteValor() == null || orc.getLimiteValor().compareTo(BigDecimal.ZERO) <= 0) continue;
            BigDecimal gasto = gastoPorCat.getOrDefault(orc.getCategoriaNormalizada(), BigDecimal.ZERO);
            BigDecimal pct = gasto.multiply(new BigDecimal("100")).divide(orc.getLimiteValor(), 0, RoundingMode.HALF_UP);
            if (pct.compareTo(new BigDecimal("100")) >= 0) {
                alertas.add(orc.getCategoria() + " ESTOURADO (" + pct + "%: R$ " + formatBr(gasto) + " / R$ " + formatBr(orc.getLimiteValor()) + ")");
            } else if (pct.compareTo(new BigDecimal("80")) >= 0) {
                alertas.add(orc.getCategoria() + " em atenção (" + pct + "% do teto)");
            }
        }
        return alertas;
    }

    private String montarResumoMercadoProTexto(Usuario usuario) {
        if (!AuthService.isContaProEfetiva(usuario, pluggyAllowedEmail)) {
            return "O radar de mercado e investimentos é exclusivo para contas PRO.";
        }
        if (mercadoDadosService == null) {
            return "Dados de mercado indisponíveis no momento.";
        }
        IndicadoresMercadoDTO ind = mercadoDadosService.obterIndicadoresBcb();
        StringBuilder sb = new StringBuilder("Mercado & Oportunidades (PRO):\n");
        if (ind != null) {
            sb.append("• Selic: ").append(ind.selicMetaAnual()).append("% | CDI: ").append(ind.cdiAnual())
                    .append("% | IPCA: ").append(ind.ipcaMensal()).append("%\n");
        }
        List<String> opps = listarOportunidadesCompraPro(usuario.getId(), false);
        if (opps.isEmpty()) {
            sb.append("• Nenhum ativo monitorado atingiu Preço Teto Barsi ou desconto relevante hoje.");
        } else {
            opps.forEach(o -> sb.append("• ").append(o).append("\n"));
        }
        return sb.toString().trim();
    }

    private List<String> listarOportunidadesCompraPro(Long usuarioId, boolean apenasNovosNoDia) {
        if (mercadoDadosService == null) return List.of();
        String tickersTexto = "BBAS3,TAEE11,BBSE3,MXRF11,HGLG11,IVVB11";
        if (estrategiaRepository != null) {
            tickersTexto = estrategiaRepository.findByUsuarioId(usuarioId)
                    .map(EstrategiaCarteira::getTickersMonitorados)
                    .orElse(tickersTexto);
        }
        List<String> tickers = Arrays.stream(tickersTexto.split(",")).map(String::trim).filter(s -> !s.isBlank()).toList();
        List<AtivoMercadoDTO> radar = Optional.ofNullable(mercadoDadosService.obterRadarMercado(tickers)).orElse(List.of());
        LocalDate hoje = LocalDate.now(ZONA_BR);
        if (alertasCompraEnviadosPorDia.size() > 2_000) {
            alertasCompraEnviadosPorDia.entrySet().removeIf(e -> !hoje.equals(e.getValue()));
        }

        return radar.stream()
                .filter(a -> "COMPRA FORTE".equals(a.recomendacaoCompra())
                        || "BOM PARA COMPRAR".equals(a.recomendacaoCompra())
                        || (a.variacao52SemPct() != null && a.variacao52SemPct().compareTo(new BigDecimal("-5.0")) <= 0))
                .sorted(Comparator.comparingInt(com.marcosdev7.investimentos.service.InvestimentosService::pontuarAtratividadeCompra).reversed())
                .filter(a -> {
                    if (!apenasNovosNoDia) return true;
                    String chave = usuarioId + ":" + a.ticker();
                    LocalDate ultimo = alertasCompraEnviadosPorDia.get(chave);
                    if (hoje.equals(ultimo)) {
                        return false;
                    }
                    alertasCompraEnviadosPorDia.put(chave, hoje);
                    return true;
                })
                .limit(4)
                .map(this::formatarLinhaOportunidadeCompra)
                .toList();
    }

    private String formatarLinhaOportunidadeCompra(AtivoMercadoDTO a) {
        String selo = a.recomendacaoCompra() != null ? a.recomendacaoCompra() : "OPORTUNIDADE";
        if ("Tesouro Direto".equals(a.classe())) {
            return "[" + selo + "] " + a.ticker() + ": " + a.dividendYield12m() + "% a.a. (juro real atrativo)";
        }
        StringBuilder sb = new StringBuilder("[").append(selo).append("] ").append(a.ticker())
                .append(": R$ ").append(formatBr(a.precoAtual()));
        if (a.precoTetoBarsi() != null && a.margemBarsiPct() != null && a.margemBarsiPct().compareTo(BigDecimal.ZERO) >= 0) {
            sb.append(" • abaixo do Teto Barsi R$ ").append(formatBr(a.precoTetoBarsi()))
                    .append(" (+").append(a.margemBarsiPct()).append("%)");
        } else if (a.variacao52SemPct() != null && a.variacao52SemPct().compareTo(BigDecimal.ZERO) < 0) {
            sb.append(" (").append(a.variacao52SemPct()).append("% da máx. 52s)");
        }
        return sb.toString();
    }

    private boolean enviarPeloCanal(String canal, String chatId, String texto) {
        if ("WHATSAPP".equalsIgnoreCase(canal)) {
            return whatsAppBridge.enviarMensagem(chatId, texto);
        }
        return telegramCanal.enviarMensagem(chatId, texto);
    }

    private String gerarCodigoSeguro() {
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(ALFABETO_CODIGO.charAt(RANDOM.nextInt(ALFABETO_CODIGO.length())));
        }
        return sb.toString();
    }

    private String formatBr(BigDecimal valor) {
        if (valor == null) return "0,00";
        return String.format(Locale.ROOT, "%.2f", valor).replace(".", ",");
    }

    private Usuario exigirUsuarioAutenticado() {
        Usuario usuario = AuthService.obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        return usuario;
    }
}

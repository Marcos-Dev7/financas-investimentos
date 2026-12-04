package com.marcosdev7.mensageria.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.mensageria.domain.MensageriaVinculo;
import com.marcosdev7.mensageria.dto.MensageriaStatusDTO;
import com.marcosdev7.mensageria.repository.MensageriaVinculoRepository;
import com.marcosdev7.planejador.service.ExtratoImportadorService;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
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
    private static final Pattern PAGAR_PATTERN = Pattern.compile("^(?:/pagar|pagar)\\s+#?(\\d+)$", Pattern.CASE_INSENSITIVE);

    private final MensageriaVinculoRepository vinculoRepository;
    private final DespesaRepository despesaRepository;
    private final TelegramCanalMensageria telegramCanal;
    private final WhatsAppBridgeCanalMensageria whatsAppBridge;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.telegram.bot-username:}")
    private String telegramBotUsername;

    @Value("${app.telegram.webhook-secret:}")
    private String telegramWebhookSecret;

    @Value("${app.whatsapp.webhook-secret:}")
    private String whatsappWebhookSecret;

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
            if (vinculo == null) {
                return "Código inválido ou expirado. Gere um novo código no painel do FinancialFamily.";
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
                    + "• /contas — lista despesas pendentes do mês\n"
                    + "• /pagar 123 — dá baixa na despesa #123\n"
                    + "• /gastei 45,90 Mercado — lança despesa já paga hoje";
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
            if (valor.compareTo(BigDecimal.ZERO) <= 0) {
                return "Informe um valor maior que zero. Exemplo: /gastei 45,90 Mercado";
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
            List<Despesa> vencendo = despesaRepository.findByMesAndAnoAndUsuarioId(mesAtual, hoje.getYear(), vinculo.getUsuario().getId())
                    .stream()
                    .filter(d -> !Boolean.TRUE.equals(d.getIsPaga()) && d.getDataVencimento() != null
                            && !d.getDataVencimento().isAfter(limite))
                    .toList();
            if (vencendo.isEmpty()) continue;

            StringBuilder sb = new StringBuilder("FinancialFamily — Contas vencendo até ").append(limite.format(DATA_BR_CURTA)).append(":\n");
            for (Despesa d : vencendo) {
                sb.append("• #").append(d.getId()).append(" ").append(d.getDescricao())
                        .append(" — R$ ").append(formatBr(d.getValor()))
                        .append(" (").append(d.getDataVencimento().format(DATA_BR_CURTA)).append(")\n");
            }
            sb.append("\nResponda /pagar ID para dar baixa.");
            enviarPeloCanal(vinculo.getCanal(), vinculo.getChatId(), sb.toString());
        }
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

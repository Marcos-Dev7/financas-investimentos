package com.marcosdev7.openfinance.controller;

import com.marcosdev7.openfinance.dto.ContaPluggyDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceStatusDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceVisaoDTO;
import com.marcosdev7.openfinance.service.PluggyOpenFinanceService;
import com.marcosdev7.planejador.dto.ItemImportadoPreviewDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@Tag(name = "Open Finance (Privado)", description = "Conector opcional Meu Pluggy restrito à conta autorizada no servidor")
@RequestMapping("/openfinance")
public class OpenFinanceController {

    private final PluggyOpenFinanceService pluggyOpenFinanceService;

    @Operation(summary = "Verifica se a integração Open Finance está habilitada para o usuário autenticado")
    @GetMapping("/status")
    public ResponseEntity<OpenFinanceStatusDTO> status() {
        return ResponseEntity.ok(pluggyOpenFinanceService.obterStatus());
    }

    @Operation(summary = "Retorna visão consolidada das conexões, contas, cartões e investimentos no Meu Pluggy")
    @GetMapping("/visao")
    public ResponseEntity<OpenFinanceVisaoDTO> visao(
            @RequestParam(defaultValue = "false") boolean atualizar) {
        return ResponseEntity.ok(pluggyOpenFinanceService.obterVisaoCompleta(atualizar));
    }

    @Operation(summary = "Solicita sincronização em tempo real dos bancos conectados na Pluggy")
    @PostMapping("/sincronizar")
    public ResponseEntity<OpenFinanceVisaoDTO> sincronizarBancos() {
        return ResponseEntity.ok(pluggyOpenFinanceService.sincronizarItensNosBancos());
    }

    @Operation(summary = "Lista as contas bancárias e cartões vinculados aos itens configurados no Meu Pluggy")
    @GetMapping("/contas")
    public ResponseEntity<List<ContaPluggyDTO>> listarContas() {
        return ResponseEntity.ok(pluggyOpenFinanceService.listarContasConectadas());
    }

    @Operation(summary = "Busca transações recentes de uma conta no Meu Pluggy para revisão e importação")
    @GetMapping("/transacoes")
    public ResponseEntity<List<ItemImportadoPreviewDTO>> buscarTransacoes(
            @RequestParam String accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        return ResponseEntity.ok(pluggyOpenFinanceService.buscarTransacoesPreview(accountId, de, ate));
    }

    @Operation(summary = "Recebe notificações em tempo real (Webhooks) da Pluggy API com validação de assinatura/segredo")
    @PostMapping("/webhook")
    public ResponseEntity<Map<String, String>> receberWebhook(
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestHeader(value = "X-Pluggy-Signature", required = false) String pluggySignature) {
        pluggyOpenFinanceService.processarWebhook(rawBody, webhookSecret, pluggySignature);
        return ResponseEntity.ok(Map.of("status", "ok"));
    }
}

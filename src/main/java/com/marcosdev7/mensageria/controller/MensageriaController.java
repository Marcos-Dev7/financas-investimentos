package com.marcosdev7.mensageria.controller;

import com.marcosdev7.mensageria.dto.MensageriaStatusDTO;
import com.marcosdev7.mensageria.service.MensageriaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequiredArgsConstructor
@Tag(name = "Mensageria & Alertas", description = "Alertas de vencimentos e baixas via Telegram (gratuito) e ponte Meta WhatsApp Cloud API")
@RequestMapping("/mensageria")
public class MensageriaController {

    private final MensageriaService mensageriaService;

    @Operation(summary = "Consulta status da integração de alertas no celular do usuário")
    @GetMapping("/status")
    public ResponseEntity<MensageriaStatusDTO> status() {
        return ResponseEntity.ok(mensageriaService.obterStatus());
    }

    @Operation(summary = "Gera código temporário para vincular o Telegram do usuário")
    @PostMapping("/vincular")
    public ResponseEntity<MensageriaStatusDTO> gerarCodigo(
            @RequestParam(defaultValue = "true") boolean notificarVencimentos) {
        return ResponseEntity.ok(mensageriaService.gerarCodigoVinculacao(notificarVencimentos));
    }

    @Operation(summary = "Remove o vínculo de mensageria do usuário")
    @DeleteMapping("/vincular")
    public ResponseEntity<Void> desvincular() {
        mensageriaService.desvincular();
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Envia uma mensagem de teste para o celular vinculado")
    @PostMapping("/testar")
    public ResponseEntity<Map<String, Object>> testar() {
        boolean ok = mensageriaService.enviarMensagemTeste();
        return ResponseEntity.ok(Map.of("enviado", ok));
    }

    @Operation(summary = "Webhook oficial do Bot do Telegram (validado por X-Telegram-Bot-Api-Secret-Token)")
    @PostMapping("/telegram/webhook")
    public ResponseEntity<Map<String, String>> webhookTelegram(
            @RequestBody(required = false) String rawBody,
            @RequestHeader(value = "X-Telegram-Bot-Api-Secret-Token", required = false) String secretHeader) {
        String status = mensageriaService.processarWebhookTelegram(rawBody, secretHeader);
        return ResponseEntity.ok(Map.of("status", status));
    }

    @Operation(summary = "Ponte para Webhook da Meta WhatsApp Cloud API")
    @PostMapping("/whatsapp/webhook")
    public ResponseEntity<Map<String, String>> webhookWhatsApp(
            @RequestHeader(value = "X-Webhook-Secret", required = false) String secretHeader) {
        mensageriaService.validarWebhookWhatsAppBridge(secretHeader);
        return ResponseEntity.ok(Map.of("status", "ok"));
    }
}

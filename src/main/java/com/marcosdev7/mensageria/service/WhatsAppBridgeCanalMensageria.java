package com.marcosdev7.mensageria.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Ponte pronta para Meta WhatsApp Cloud API.
 * Ativada automaticamente quando WHATSAPP_CLOUD_TOKEN e WHATSAPP_PHONE_NUMBER_ID estiverem configurados.
 */
@Slf4j
@Service
public class WhatsAppBridgeCanalMensageria implements CanalMensageria {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    @Value("${app.whatsapp.cloud-token:}")
    private String cloudToken;

    @Value("${app.whatsapp.phone-number-id:}")
    private String phoneNumberId;

    @Override
    public String getCanal() {
        return "WHATSAPP";
    }

    @Override
    public boolean isHabilitado() {
        return cloudToken != null && !cloudToken.isBlank()
                && phoneNumberId != null && !phoneNumberId.isBlank();
    }

    @Override
    public boolean enviarMensagem(String destinoId, String texto) {
        if (!isHabilitado() || destinoId == null || destinoId.isBlank() || texto == null || texto.isBlank()) {
            return false;
        }
        try {
            String phoneIdLimpo = phoneNumberId.replaceAll("[^0-9]", "");
            String url = "https://graph.facebook.com/v21.0/" + phoneIdLimpo + "/messages";
            String payload = objectMapper.writeValueAsString(Map.of(
                    "messaging_product", "whatsapp",
                    "to", destinoId.replaceAll("[^0-9]", ""),
                    "type", "text",
                    "text", Map.of("body", texto)
            ));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + cloudToken.trim())
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return true;
            }
            log.warn("WhatsApp Cloud API retornou status {}", resp.statusCode());
            return false;
        } catch (Exception e) {
            log.warn("Erro ao enviar mensagem via WhatsApp Bridge: {}", e.getMessage());
            return false;
        }
    }
}

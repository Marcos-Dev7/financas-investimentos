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

@Slf4j
@Service
public class TelegramCanalMensageria implements CanalMensageria {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    @Value("${app.telegram.bot-token:}")
    private String botToken;

    @Override
    public String getCanal() {
        return "TELEGRAM";
    }

    @Override
    public boolean isHabilitado() {
        return botToken != null && !botToken.isBlank();
    }

    @Override
    public boolean enviarMensagem(String destinoId, String texto) {
        if (!isHabilitado() || destinoId == null || destinoId.isBlank() || texto == null || texto.isBlank()) {
            return false;
        }
        try {
            String url = "https://api.telegram.org/bot" + botToken.trim() + "/sendMessage";
            String payload = objectMapper.writeValueAsString(Map.of(
                    "chat_id", destinoId.trim(),
                    "text", texto
            ));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> resp = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return true;
            }
            log.warn("Telegram API retornou status {}", resp.statusCode());
            return false;
        } catch (Exception e) {
            log.warn("Erro ao enviar mensagem via Telegram: {}", e.getMessage());
            return false;
        }
    }
}

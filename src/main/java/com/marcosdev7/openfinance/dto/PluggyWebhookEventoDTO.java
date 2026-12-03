package com.marcosdev7.openfinance.dto;

public record PluggyWebhookEventoDTO(
        String eventId,
        String evento,
        String itemId,
        String instituicao,
        String recebidoEm
) {}

package com.marcosdev7.mensageria.dto;

public record MensageriaStatusDTO(
        boolean telegramHabilitadoServidor,
        boolean whatsappBridgeConfigurado,
        String botUsername,
        boolean vinculado,
        String canal,
        boolean notificarVencimentos,
        String codigoVinculacao
) {}

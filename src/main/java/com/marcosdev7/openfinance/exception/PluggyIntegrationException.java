package com.marcosdev7.openfinance.exception;

/**
 * Exceção lançada quando a comunicação com o provedor Open Finance (Pluggy) falha ou recusa a requisição.
 */
public class PluggyIntegrationException extends RuntimeException {
    public PluggyIntegrationException(String message) {
        super(message);
    }
}

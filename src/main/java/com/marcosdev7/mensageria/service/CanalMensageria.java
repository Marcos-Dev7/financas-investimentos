package com.marcosdev7.mensageria.service;

public interface CanalMensageria {
    String getCanal();
    boolean isHabilitado();
    boolean enviarMensagem(String destinoId, String texto);
}

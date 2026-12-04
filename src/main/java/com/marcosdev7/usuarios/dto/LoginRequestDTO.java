package com.marcosdev7.usuarios.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record LoginRequestDTO(
        @NotBlank(message = "O e-mail é obrigatório")
        @Email(message = "Formato de e-mail inválido")
        String email,

        @NotBlank(message = "A senha é obrigatória")
        String senha,

        Boolean manterConectado
) {
    public LoginRequestDTO(String email, String senha) {
        this(email, senha, false);
    }
}

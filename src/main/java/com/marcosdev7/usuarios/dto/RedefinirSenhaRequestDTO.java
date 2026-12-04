package com.marcosdev7.usuarios.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RedefinirSenhaRequestDTO(
        @NotBlank(message = "O token de recuperação é obrigatório")
        String token,

        @NotBlank(message = "A nova senha é obrigatória")
        String novaSenha,

        @NotBlank(message = "A confirmação da nova senha é obrigatória")
        String confirmacaoNovaSenha,

        @Size(max = 100)
        String identificador
) {
    public RedefinirSenhaRequestDTO(String token, String novaSenha, String confirmacaoNovaSenha) {
        this(token, novaSenha, confirmacaoNovaSenha, null);
    }
}

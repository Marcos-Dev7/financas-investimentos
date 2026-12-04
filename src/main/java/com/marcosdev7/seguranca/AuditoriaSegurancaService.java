package com.marcosdev7.seguranca;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditoriaSegurancaService {

    private final AuditoriaSegurancaRepository auditoriaRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void registrarEvento(Long usuarioId, String email, String evento, String detalhes) {
        try {
            String mascarado = mascararEmail(email);
            String detLimpo = detalhes != null && detalhes.length() > 255 ? detalhes.substring(0, 255) : detalhes;
            auditoriaRepository.save(new AuditoriaSeguranca(usuarioId, mascarado, evento, detLimpo));
        } catch (Exception e) {
            log.debug("Falha ao registrar evento de auditoria {}: {}", evento, e.getMessage());
        }
    }

    public static String mascararEmail(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        String limpo = email.trim().toLowerCase();
        int at = limpo.indexOf('@');
        if (at <= 1) {
            return at == 1 ? limpo.charAt(0) + "***" + limpo.substring(at) : "***";
        }
        return limpo.substring(0, Math.min(2, at)) + "***" + limpo.substring(at);
    }

    public static String mascararTelefone(String telefone) {
        if (telefone == null || telefone.isBlank()) {
            return null;
        }
        String dig = telefone.replaceAll("\\D", "");
        if (dig.length() <= 4) {
            return "***";
        }
        return "***" + dig.substring(dig.length() - 4);
    }
}

package com.marcosdev7.openfinance.service;

import com.marcosdev7.openfinance.dto.OpenFinanceStatusDTO;
import com.marcosdev7.planejador.repository.TransacaoImportadaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class PluggyOpenFinanceServiceTest {

    @Mock
    private TransacaoImportadaRepository transacaoImportadaRepository;

    @InjectMocks
    private PluggyOpenFinanceService service;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Fail-closed: deve ocultar e bloquear Open Finance para usuário não autorizado")
    void deveBloquearUsuarioNaoAutorizado() {
        ReflectionTestUtils.setField(service, "pluggyClientId", "client-id");
        ReflectionTestUtils.setField(service, "pluggyClientSecret", "client-secret");
        ReflectionTestUtils.setField(service, "pluggyAllowedEmail", "dono@financialfamily.com.br");
        ReflectionTestUtils.setField(service, "pluggyItemIdsRaw", "11111111-1111-1111-1111-111111111111");

        Usuario outro = new Usuario(2L, "Visitante", "outro@email.com", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(outro, null, outro.getAuthorities())
        );

        OpenFinanceStatusDTO status = service.obterStatus();
        assertThat(status.habilitado()).isFalse();
        assertThat(status.totalItensConfigurados()).isZero();

        assertThatThrownBy(() -> service.listarContasConectadas())
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.buscarTransacoesPreview("11111111-1111-1111-1111-111111111111", null, null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("Deve habilitar status apenas para o e-mail autorizado com e-mail verificado e validar UUID")
    void deveHabilitarApenasParaDonoAutorizado() {
        ReflectionTestUtils.setField(service, "pluggyClientId", "client-id");
        ReflectionTestUtils.setField(service, "pluggyClientSecret", "client-secret");
        ReflectionTestUtils.setField(service, "pluggyAllowedEmail", "dono@financialfamily.com.br");
        ReflectionTestUtils.setField(service, "pluggyItemIdsRaw", "11111111-1111-1111-1111-111111111111,invalido");

        Usuario dono = new Usuario(1L, "Marcos", "DONO@financialfamily.com.br", "hash");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(dono, null, dono.getAuthorities())
        );

        OpenFinanceStatusDTO status = service.obterStatus();
        assertThat(status.habilitado()).isTrue();
        assertThat(status.totalItensConfigurados()).isEqualTo(1);

        assertThatThrownBy(() -> service.buscarTransacoesPreview("https://evil.site/ssrf", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("inválido");
    }
}

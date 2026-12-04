package com.marcosdev7.usuarios.security;

import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.repository.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SecurityFilterTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Deve rejeitar JWT antigo após incremento de tokenVersion (logout/troca de senha)")
    void deveRejeitarJwtComTokenVersionDesatualizada() throws Exception {
        TokenService tokenService = new TokenService();
        ReflectionTestUtils.setField(tokenService, "secret", "chave-secreta-teste-seguranca-2026-32chars");
        tokenService.inicializarChave();

        SecurityFilter filter = new SecurityFilter(tokenService, usuarioRepository);
        ReflectionTestUtils.setField(filter, "allowedOriginsRaw", "http://localhost:8080");

        Usuario usuario = new Usuario(1L, "Marcos", "marcos@email.com", "hash");
        String jwtAntigo = tokenService.gerarToken(usuario);

        // Simula logout / alteração de senha incrementando tokenVersion no banco
        usuario.incrementarTokenVersion();
        when(usuarioRepository.findByEmailIgnoreCase("marcos@email.com")).thenReturn(Optional.of(usuario));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/auth/me");
        request.addHeader("Authorization", "Bearer " + jwtAntigo);
        filter.doFilterInternal(request, new MockHttpServletResponse(), mock(FilterChain.class));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("Deve exigir X-FF-Client em mutações autenticadas via cookie HttpOnly (anti-CSRF)")
    void deveExigirHeaderCustomizadoParaMutacoesViaCookie() throws Exception {
        TokenService tokenService = new TokenService();
        ReflectionTestUtils.setField(tokenService, "secret", "chave-secreta-teste-seguranca-2026-32chars");
        tokenService.inicializarChave();

        SecurityFilter filter = new SecurityFilter(tokenService, usuarioRepository);
        ReflectionTestUtils.setField(filter, "allowedOriginsRaw", "https://financialfamily.com.br");

        Usuario usuario = new Usuario(1L, "Marcos", "marcos@email.com", "hash");
        String jwt = tokenService.gerarToken(usuario);

        // Tentativa POST via cookie sem X-FF-Client (ex.: CSRF cross-site) deve ser ignorada
        MockHttpServletRequest postSemHeader = new MockHttpServletRequest("POST", "/despesas");
        postSemHeader.setCookies(new Cookie(SecurityFilter.SESSION_COOKIE_NAME, jwt));
        filter.doFilterInternal(postSemHeader, new MockHttpServletResponse(), mock(FilterChain.class));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        // POST com X-FF-Client e Origin permitida autentica normalmente
        when(usuarioRepository.findByEmailIgnoreCase("marcos@email.com")).thenReturn(Optional.of(usuario));
        MockHttpServletRequest postValido = new MockHttpServletRequest("POST", "/despesas");
        postValido.setCookies(new Cookie(SecurityFilter.SESSION_COOKIE_NAME, jwt));
        postValido.addHeader("X-FF-Client", "web");
        postValido.addHeader("Origin", "https://financialfamily.com.br");
        filter.doFilterInternal(postValido, new MockHttpServletResponse(), mock(FilterChain.class));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }
}

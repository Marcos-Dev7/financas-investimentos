package com.marcosdev7.usuarios.security;

import com.marcosdev7.usuarios.repository.UsuarioRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class SecurityFilter extends OncePerRequestFilter {

    public static final String SESSION_COOKIE_NAME = "ff_session";

    private final TokenService tokenService;
    private final UsuarioRepository usuarioRepository;

    @Value("${app.cors.allowed-origins:http://localhost:8080,http://127.0.0.1:8080}")
    private String allowedOriginsRaw;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String bearerToken = recuperarBearer(request);
        String cookieToken = bearerToken == null ? recuperarCookie(request) : null;
        String tokenJWT = bearerToken != null ? bearerToken : cookieToken;

        if (tokenJWT != null) {
            boolean autenticadoViaCookie = (bearerToken == null);
            if (!autenticadoViaCookie || passarProtecaoCsrfCookie(request)) {
                TokenService.TokenClaims claims = tokenService.validarTokenComVersao(tokenJWT);
                if (claims != null && claims.email() != null && claims.tokenVersion() != null) {
                    usuarioRepository.findByEmailIgnoreCase(claims.email())
                            .or(() -> usuarioRepository.findByEmail(claims.email()))
                            .filter(usuario -> Boolean.TRUE.equals(usuario.getEmailVerificado()))
                            .filter(usuario -> {
                                long versaoAtual = usuario.getTokenVersion() != null ? usuario.getTokenVersion() : 0L;
                                return claims.tokenVersion().equals(versaoAtual);
                            })
                            .ifPresent(usuario -> {
                                var authentication = new UsernamePasswordAuthenticationToken(
                                        usuario, null, usuario.getAuthorities()
                                );
                                SecurityContextHolder.getContext().setAuthentication(authentication);
                            });
                }
            }
        }

        filterChain.doFilter(request, response);
    }

    private boolean passarProtecaoCsrfCookie(HttpServletRequest request) {
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        String customHeader = request.getHeader("X-FF-Client");
        if (!"web".equalsIgnoreCase(customHeader)) {
            return false;
        }
        String origin = request.getHeader("Origin");
        if (origin != null && !origin.isBlank()) {
            return origensPermitidas().contains(origin.trim().toLowerCase());
        }
        return true;
    }

    private Set<String> origensPermitidas() {
        if (allowedOriginsRaw == null || allowedOriginsRaw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(allowedOriginsRaw.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(s -> s.replaceAll("/+$", "").toLowerCase())
                .collect(Collectors.toSet());
    }

    private String recuperarBearer(HttpServletRequest request) {
        String authorizationHeader = request.getHeader("Authorization");
        if (authorizationHeader != null && authorizationHeader.startsWith("Bearer ")) {
            return authorizationHeader.substring(7).trim();
        }
        return null;
    }

    private String recuperarCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie c : cookies) {
            if (SESSION_COOKIE_NAME.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                return c.getValue().trim();
            }
        }
        return null;
    }
}

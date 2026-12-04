package com.marcosdev7.usuarios.controller;

import com.marcosdev7.financas.dto.DadosErroMensagemDTO;
import com.marcosdev7.usuarios.dto.*;
import com.marcosdev7.usuarios.security.SecurityFilter;
import com.marcosdev7.usuarios.service.AuthService;
import com.marcosdev7.usuarios.service.PortabilidadeLgpdService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@Tag(name = "Autenticação & Perfil", description = "Cadastro com validação de e-mail, login JWT e gestão de perfil")
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;

    @Autowired(required = false)
    private PortabilidadeLgpdService portabilidadeLgpdService;

    @Value("${app.public-base-url:}")
    private String publicBaseUrl;

    @Value("${app.cors.allowed-origins:http://localhost:8080,http://127.0.0.1:8080}")
    private String allowedOrigins;

    @Operation(summary = "Cadastra um novo usuário e envia código por e-mail",
            description = "Valida força da senha e confirmação, salva com BCrypt e envia código de 6 dígitos para confirmação.")
    @PostMapping("/registrar")
    public ResponseEntity<CadastroResponseDTO> registrar(@RequestBody @Valid CadastroUsuarioDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.registrar(dto));
    }

    @Operation(summary = "Valida o código de 6 dígitos enviado por e-mail",
            description = "Confirma o e-mail do usuário e já retorna o token JWT de sessão.")
    @PostMapping("/verificar-email")
    public ResponseEntity<AuthResponseDTO> verificarEmail(@RequestBody @Valid VerificarEmailDTO dto) {
        return ResponseEntity.ok(authService.verificarEmail(dto));
    }

    @Operation(summary = "Reenvia o código de verificação para o e-mail",
            description = "Gera um novo código de 6 dígitos válido por 15 minutos e envia ao e-mail do usuário.")
    @PostMapping("/reenviar-codigo")
    public ResponseEntity<CadastroResponseDTO> reenviarCodigo(@RequestBody @Valid ReenviarCodigoDTO dto) {
        return ResponseEntity.ok(authService.reenviarCodigo(dto));
    }

    @Operation(summary = "Realiza login na plataforma",
            description = "Autentica e-mail e senha (exige e-mail verificado). Se 2FA estiver ativo, retorna desafio 2FA sem emitir JWT.")
    @PostMapping("/login")
    public ResponseEntity<AuthResponseDTO> login(
            @RequestBody @Valid LoginRequestDTO dto,
            HttpServletRequest request,
            HttpServletResponse response) {
        AuthResponseDTO resp = authService.login(dto);
        if (Boolean.TRUE.equals(dto.manterConectado()) && resp.token() != null && !resp.token().isBlank()) {
            aplicarCookieSessao(response, request, resp.token(), Duration.ofHours(24));
        }
        return ResponseEntity.ok(resp);
    }

    @Operation(summary = "Valida o código de 6 dígitos da verificação em 2 fatores (2FA)",
            description = "Conclui o login após validar o código TOTP (App) ou código enviado por e-mail e retorna o token JWT.")
    @PostMapping("/verificar-2fa")
    public ResponseEntity<AuthResponseDTO> verificarDoisFatores(
            @RequestBody @Valid Verificar2FaDTO dto,
            HttpServletRequest request,
            HttpServletResponse response) {
        AuthResponseDTO resp = authService.verificarDoisFatores(dto);
        if (Boolean.TRUE.equals(dto.manterConectado()) && resp.token() != null && !resp.token().isBlank()) {
            aplicarCookieSessao(response, request, resp.token(), Duration.ofHours(24));
        }
        return ResponseEntity.ok(resp);
    }

    @Operation(summary = "Restaura sessão ativa via cookie HttpOnly seguro",
            description = "Retorna token de memória e perfil do usuário quando autenticado via cookie HttpOnly.")
    @GetMapping("/sessao")
    public ResponseEntity<AuthResponseDTO> restaurarSessao() {
        return ResponseEntity.ok(authService.obterSessaoAtualComToken());
    }

    @Operation(summary = "Encerra sessão e revoga tokens JWT emitidos anteriormente",
            description = "Incrementa a versão de token da conta e limpa o cookie HttpOnly.")
    @PostMapping("/logout")
    public ResponseEntity<DadosErroMensagemDTO> logout(HttpServletRequest request, HttpServletResponse response) {
        authService.encerrarSessaoAtual();
        aplicarCookieSessao(response, request, "", Duration.ZERO);
        return ResponseEntity.ok(new DadosErroMensagemDTO("Sessão encerrada com sucesso."));
    }

    @Operation(summary = "Ativa 2FA via E-mail para a conta logada",
            description = "Exige confirmação da senha atual e passa a exigir código de 6 dígitos por e-mail a cada login.")
    @PostMapping("/2fa/ativar-email")
    public ResponseEntity<UsuarioResponseDTO> ativar2FaEmail(@RequestBody @Valid Configurar2FaSenhaDTO dto) {
        return ResponseEntity.ok(authService.ativar2FaEmail(dto));
    }

    @Operation(summary = "Inicia configuração de 2FA via App Autenticador (TOTP)",
            description = "Gera uma chave Base32 (RFC 6238) e URI otpauth:// para cadastro no Google Authenticator, Authy ou Apple Senhas.")
    @PostMapping("/2fa/totp/iniciar")
    public ResponseEntity<IniciarTotpResponseDTO> iniciarTotp() {
        return ResponseEntity.ok(authService.iniciarConfiguracaoTotp());
    }

    @Operation(summary = "Confirma e ativa 2FA via App Autenticador (TOTP)",
            description = "Valida senha atual e o código de 6 dígitos do app autenticador para concluir a ativação do 2FA.")
    @PostMapping("/2fa/totp/confirmar")
    public ResponseEntity<UsuarioResponseDTO> confirmarTotp(@RequestBody @Valid ConfirmarTotpDTO dto) {
        return ResponseEntity.ok(authService.confirmarConfiguracaoTotp(dto));
    }

    @Operation(summary = "Desativa a verificação em 2 fatores (2FA)",
            description = "Exige confirmação da senha atual e remove o segundo fator da conta.")
    @PostMapping("/2fa/desativar")
    public ResponseEntity<UsuarioResponseDTO> desativar2Fa(@RequestBody @Valid Configurar2FaSenhaDTO dto) {
        return ResponseEntity.ok(authService.desativar2Fa(dto));
    }

    @Operation(summary = "Solicita link de recuperação de senha",
            description = "Localiza a conta por e-mail principal, e-mail de recuperação ou telefone e envia link de redefinição.")
    @PostMapping("/esqueci-senha")
    public ResponseEntity<EsqueciSenhaResponseDTO> esqueciSenha(
            @RequestBody @Valid EsqueciSenhaRequestDTO dto,
            HttpServletRequest request) {
        String baseSegura = resolverBaseUrlSegura(request);
        return ResponseEntity.ok(authService.solicitarRecuperacaoSenha(dto, baseSegura));
    }

    @Operation(summary = "Redefine a senha com token de recuperação",
            description = "Valida o token enviado no link de recuperação e atualiza a senha do usuário.")
    @PostMapping("/redefinir-senha")
    public ResponseEntity<DadosErroMensagemDTO> redefinirSenha(@RequestBody @Valid RedefinirSenhaRequestDTO dto) {
        authService.redefinirSenha(dto);
        return ResponseEntity.ok(new DadosErroMensagemDTO("Senha redefinida com sucesso. Já pode fazer login."));
    }

    @Operation(summary = "Dados do perfil autenticado",
            description = "Retorna os dados do usuário logado.")
    @GetMapping("/me")
    public ResponseEntity<UsuarioResponseDTO> me() {
        return ResponseEntity.ok(authService.obterPerfilAtual());
    }

    @Operation(summary = "Exporta todos os dados pessoais e financeiros do titular (Portabilidade LGPD)",
            description = "Gera JSON estruturado com os dados do usuário autenticado conforme Art. 18, V da LGPD.")
    @GetMapping("/exportar-dados")
    public ResponseEntity<Map<String, Object>> exportarDados() {
        if (portabilidadeLgpdService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"financialfamily-meus-dados-lgpd.json\"")
                .body(portabilidadeLgpdService.exportarDadosTitular());
    }

    @Operation(summary = "Atualiza os dados da conta do usuário logado",
            description = "Permite alterar nome e e-mail do usuário autenticado e retorna um novo token JWT atualizado.")
    @PutMapping("/perfil")
    public ResponseEntity<AuthResponseDTO> atualizarPerfil(@RequestBody @Valid AtualizarPerfilDTO dto) {
        return ResponseEntity.ok(authService.atualizarPerfil(dto));
    }

    @Operation(summary = "Altera a senha do usuário logado",
            description = "Valida a senha atual, aplica as regras de senha forte + confirmação e atualiza o hash BCrypt.")
    @PutMapping("/alterar-senha")
    public ResponseEntity<DadosErroMensagemDTO> alterarSenha(@RequestBody @Valid AlterarSenhaDTO dto) {
        authService.alterarSenha(dto);
        return ResponseEntity.ok(new DadosErroMensagemDTO("Senha alterada com sucesso"));
    }

    @Operation(summary = "Exclui a conta do usuário logado",
            description = "Remove permanentemente a conta do usuário e seus lançamentos vinculados.")
    @DeleteMapping("/conta")
    public ResponseEntity<Void> excluirConta(HttpServletRequest request, HttpServletResponse response) {
        authService.excluirMinhaConta();
        aplicarCookieSessao(response, request, "", Duration.ZERO);
        return ResponseEntity.noContent().build();
    }

    private String resolverBaseUrlSegura(HttpServletRequest request) {
        if (publicBaseUrl != null && !publicBaseUrl.isBlank()) {
            return publicBaseUrl.trim().replaceAll("/+$", "");
        }
        List<String> permitidas = (allowedOrigins == null || allowedOrigins.isBlank())
                ? List.of()
                : Arrays.stream(allowedOrigins.split(","))
                        .map(String::trim)
                        .map(s -> s.replaceAll("/+$", ""))
                        .filter(s -> s.startsWith("http://") || s.startsWith("https://"))
                        .toList();

        String originHeader = request.getHeader("Origin");
        if (originHeader != null && !originHeader.isBlank()) {
            String limpa = originHeader.trim().replaceAll("/+$", "");
            for (String p : permitidas) {
                if (p.equalsIgnoreCase(limpa)) {
                    return p;
                }
            }
        }

        String host = request.getHeader("Host");
        if (host != null && !host.isBlank()) {
            String proto = request.getHeader("X-Forwarded-Proto");
            String scheme = (proto != null && ("https".equalsIgnoreCase(proto) || "http".equalsIgnoreCase(proto)))
                    ? proto.toLowerCase()
                    : (request.isSecure() ? "https" : "http");
            String candidata = scheme + "://" + host.trim();
            for (String p : permitidas) {
                if (p.equalsIgnoreCase(candidata)) {
                    return p;
                }
            }
        }

        return permitidas.stream()
                .filter(p -> p.startsWith("https://"))
                .findFirst()
                .orElse(permitidas.isEmpty() ? "http://localhost:8080" : permitidas.getFirst());
    }

    private void aplicarCookieSessao(HttpServletResponse response, HttpServletRequest request, String token, Duration maxAge) {
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        boolean isHttps = request.isSecure() || "https".equalsIgnoreCase(forwardedProto);
        ResponseCookie cookie = ResponseCookie.from(SecurityFilter.SESSION_COOKIE_NAME, token)
                .httpOnly(true)
                .secure(isHttps)
                .path("/")
                .maxAge(maxAge)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}

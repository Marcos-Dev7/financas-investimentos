package com.marcosdev7.usuarios.service;

import com.marcosdev7.seguranca.AuditoriaSegurancaService;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.dto.*;
import com.marcosdev7.usuarios.repository.UsuarioRepository;
import com.marcosdev7.usuarios.security.TokenService;
import com.marcosdev7.usuarios.validation.ValidadorSenha;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int MINUTOS_EXPIRACAO_CODIGO = 15;
    private static final int MINUTOS_EXPIRACAO_RECUPERACAO = 30;
    private static final int MINUTOS_EXPIRACAO_2FA = 5;
    private static final int MAX_TENTATIVAS_2FA = 5;
    private static final int MAX_TENTATIVAS_LOGIN = 5;
    private static final int MINUTOS_BLOQUEIO_LOGIN = 15;
    private static final int MAX_TENTATIVAS_VERIFICACAO_EMAIL = 5;
    private static final int MAX_TENTATIVAS_RECUPERACAO = 5;
    private static final int DIAS_RETENCAO_NAO_VERIFICADO = 7;
    private static final int MAX_FOTO_BASE64_LEN = 750_000;
    private static final Pattern FOTO_PERFIL_PATTERN =
            Pattern.compile("^data:image/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$");

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final EmailService emailService;

    @Value("${app.pluggy.allowed-email:}")
    private String pluggyAllowedEmail;
    private final TotpService totpService;

    @Autowired(required = false)
    private AuditoriaSegurancaService auditoriaService;

    @Transactional
    public CadastroResponseDTO registrar(CadastroUsuarioDTO dto) {
        if (!Boolean.TRUE.equals(dto.aceitarTermos())) {
            throw new IllegalArgumentException("É necessário aceitar os Termos de Uso e a Política de Privacidade para criar uma conta.");
        }
        String emailNormalizado = dto.email().trim().toLowerCase();

        ValidadorSenha.validarForcaEConfirmacao(dto.senha(), dto.confirmacaoSenha());

        if (usuarioRepository.findByEmailPendenteIgnoreCase(emailNormalizado).isPresent()) {
            throw new IllegalArgumentException("Este e-mail já está em processo de confirmação em outra conta.");
        }

        Usuario usuarioExistente = usuarioRepository.findByEmail(emailNormalizado).orElse(null);
        if (usuarioExistente != null) {
            if (Boolean.TRUE.equals(usuarioExistente.getEmailVerificado())) {
                throw new IllegalArgumentException("Este e-mail já está cadastrado");
            }
            if (!passwordEncoder.matches(dto.senha(), usuarioExistente.getSenha())) {
                throw new IllegalArgumentException("Já existe um cadastro pendente de verificação para este e-mail. Use a mesma senha ou reenvie o código na tela de login.");
            }
            usuarioExistente.atualizarNome(dto.nome().trim());
            usuarioExistente.registrarAceiteTermos(dto.versaoTermos());
            return gerarEEnviarCodigo(usuarioExistente, emailNormalizado);
        }

        String senhaCriptografada = passwordEncoder.encode(dto.senha());
        Usuario novoUsuario = new Usuario(dto.nome().trim(), emailNormalizado, senhaCriptografada);
        novoUsuario.registrarAceiteTermos(dto.versaoTermos());

        return gerarEEnviarCodigo(novoUsuario, emailNormalizado);
    }

    @Transactional(dontRollbackOn = IllegalArgumentException.class)
    public AuthResponseDTO verificarEmail(VerificarEmailDTO dto) {
        String emailNormalizado = dto.email().trim().toLowerCase();
        String codigoLimpo = dto.codigo().trim();

        Usuario usuario = usuarioRepository.findByEmail(emailNormalizado)
                .orElse(null);
        boolean ehTrocaEmailPendente = false;

        if (usuario == null) {
            usuario = usuarioRepository.findByEmailPendenteIgnoreCase(emailNormalizado)
                    .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado para o e-mail informado"));
            ehTrocaEmailPendente = true;
        } else if (Boolean.TRUE.equals(usuario.getEmailVerificado())) {
            throw new IllegalArgumentException("Este e-mail já foi verificado. Faça login normalmente com sua senha.");
        }

        if (usuario.getCodigoExpiracao() == null || LocalDateTime.now().isAfter(usuario.getCodigoExpiracao())) {
            usuario.invalidarCodigoVerificacao();
            usuarioRepository.save(usuario);
            throw new IllegalArgumentException("O código de verificação expirou. Solicite um novo código.");
        }

        int tentativasAtuais = usuario.getTentativasVerificacaoEmail() == null ? 0 : usuario.getTentativasVerificacaoEmail();
        if (tentativasAtuais >= MAX_TENTATIVAS_VERIFICACAO_EMAIL) {
            usuario.invalidarCodigoVerificacao();
            usuarioRepository.save(usuario);
            throw new IllegalArgumentException("Muitas tentativas incorretas. Solicite um novo código de verificação.");
        }

        boolean codigoValido = usuario.getCodigoVerificacao() != null && MessageDigest.isEqual(
                codigoLimpo.getBytes(StandardCharsets.UTF_8),
                usuario.getCodigoVerificacao().getBytes(StandardCharsets.UTF_8)
        );
        if (!codigoValido) {
            usuario.incrementarTentativaVerificacaoEmail();
            if (usuario.getTentativasVerificacaoEmail() >= MAX_TENTATIVAS_VERIFICACAO_EMAIL) {
                usuario.invalidarCodigoVerificacao();
                usuarioRepository.save(usuario);
                throw new IllegalArgumentException("Muitas tentativas incorretas. Código invalidado — solicite um novo código.");
            }
            usuarioRepository.save(usuario);
            throw new IllegalArgumentException("Código de verificação inválido");
        }

        if (ehTrocaEmailPendente) {
            usuario.confirmarEmailPendente();
            usuario.incrementarTokenVersion();
        } else {
            usuario.confirmarEmail();
        }
        usuarioRepository.save(usuario);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "EMAIL_VERIFICADO",
                ehTrocaEmailPendente ? "Novo e-mail confirmado" : "Cadastro confirmado");

        String token = tokenService.gerarToken(usuario);
        return paraAuthResponse(token, usuario);
    }

    @Transactional
    public CadastroResponseDTO reenviarCodigo(ReenviarCodigoDTO dto) {
        String emailNormalizado = dto.email().trim().toLowerCase();

        Usuario pendente = usuarioRepository.findByEmailPendenteIgnoreCase(emailNormalizado).orElse(null);
        if (pendente != null) {
            String codigo = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
            pendente.definirEmailPendente(emailNormalizado, codigo, LocalDateTime.now().plusMinutes(MINUTOS_EXPIRACAO_CODIGO));
            usuarioRepository.save(pendente);
            boolean enviado = emailService.enviarCodigoVerificacao(emailNormalizado, pendente.getNome(), codigo);
            return new CadastroResponseDTO(
                    enviado ? "Reenviamos o código de 6 dígitos para o novo e-mail."
                            : "Falha ao enviar o código no provedor. Tente novamente em instantes.",
                    emailNormalizado, true, enviado, null
            );
        }

        Usuario usuario = usuarioRepository.findByEmail(emailNormalizado)
                .orElseThrow(() -> new IllegalArgumentException("Nenhuma conta encontrada com este e-mail"));

        if (Boolean.TRUE.equals(usuario.getEmailVerificado())) {
            throw new IllegalArgumentException("Este e-mail já foi verificado. Você já pode fazer login.");
        }

        return gerarEEnviarCodigo(usuario, usuario.getEmail());
    }

    @Transactional(dontRollbackOn = BadCredentialsException.class)
    public AuthResponseDTO login(LoginRequestDTO dto) {
        String emailNormalizado = dto.email().trim().toLowerCase();

        Usuario usuario = usuarioRepository.findByEmail(emailNormalizado)
                .orElseThrow(() -> new BadCredentialsException("E-mail ou senha inválidos"));

        LocalDateTime agora = LocalDateTime.now();
        if (usuario.estaBloqueadoParaLogin(agora)) {
            throw new BadCredentialsException(
                    "Conta temporariamente bloqueada devido a múltiplas tentativas inválidas. Tente novamente em alguns minutos.");
        }

        if (!passwordEncoder.matches(dto.senha(), usuario.getSenha())) {
            usuario.registrarFalhaLogin(MAX_TENTATIVAS_LOGIN, MINUTOS_BLOQUEIO_LOGIN);
            usuarioRepository.save(usuario);
            if (usuario.estaBloqueadoParaLogin(LocalDateTime.now())) {
                registrarAuditoria(usuario.getId(), usuario.getEmail(), "LOGIN_BLOQUEADO", "Bloqueio por tentativas inválidas");
                throw new BadCredentialsException(
                        "Conta temporariamente bloqueada por " + MINUTOS_BLOQUEIO_LOGIN
                                + " minutos após múltiplas tentativas inválidas.");
            }
            registrarAuditoria(usuario.getId(), usuario.getEmail(), "LOGIN_FALHA", "Senha incorreta");
            throw new BadCredentialsException("E-mail ou senha inválidos");
        }

        if ((usuario.getTentativasLogin() != null && usuario.getTentativasLogin() > 0) || usuario.getBloqueadoAte() != null) {
            usuario.limparFalhasLogin();
            usuarioRepository.save(usuario);
        }

        if (Boolean.FALSE.equals(usuario.getEmailVerificado())) {
            throw new IllegalArgumentException("EMAIL_NAO_VERIFICADO:" + usuario.getEmail());
        }

        if (Boolean.TRUE.equals(usuario.getDoisFatoresAtivo())) {
            String desafioToken = UUID.randomUUID().toString();
            LocalDateTime expiracao = LocalDateTime.now().plusMinutes(MINUTOS_EXPIRACAO_2FA);
            String tipo = "APP".equalsIgnoreCase(usuario.getTipoDoisFatores()) ? "APP" : "EMAIL";

            if ("APP".equals(tipo)) {
                usuario.iniciarDesafio2Fa(desafioToken, null, expiracao);
                usuarioRepository.save(usuario);
            } else {
                String codigo2Fa = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
                usuario.iniciarDesafio2Fa(desafioToken, codigo2Fa, expiracao);
                usuarioRepository.save(usuario);
                emailService.enviarCodigo2Fa(usuario.getEmail(), usuario.getNome(), codigo2Fa);
            }

            return new AuthResponseDTO(
                    null,
                    usuario.getId(),
                    usuario.getNome(),
                    usuario.getEmail(),
                    usuario.getFotoPerfil(),
                    true,
                    tipo,
                    desafioToken
            );
        }

        registrarAuditoria(usuario.getId(), usuario.getEmail(), "LOGIN_SUCESSO", "Autenticação concluída");
        String token = tokenService.gerarToken(usuario);
        return paraAuthResponse(token, usuario);
    }

    @Transactional(dontRollbackOn = BadCredentialsException.class)
    public AuthResponseDTO verificarDoisFatores(Verificar2FaDTO dto) {
        Usuario usuario = usuarioRepository.findByDesafio2FaToken(dto.desafioToken().trim())
                .orElseThrow(() -> new BadCredentialsException("Sessão de verificação 2FA inválida. Faça login novamente."));

        if (usuario.getCodigo2FaExpiracao() == null || LocalDateTime.now().isAfter(usuario.getCodigo2FaExpiracao())) {
            usuario.limparDesafio2Fa();
            usuarioRepository.save(usuario);
            throw new BadCredentialsException("O código de verificação 2FA expirou. Faça login novamente.");
        }

        int tentativasAtuais = usuario.getTentativas2Fa() == null ? 0 : usuario.getTentativas2Fa();
        if (tentativasAtuais >= MAX_TENTATIVAS_2FA) {
            usuario.limparDesafio2Fa();
            usuarioRepository.save(usuario);
            throw new BadCredentialsException("Muitas tentativas incorretas. Faça login novamente.");
        }

        String codigoInformado = dto.codigo().trim();
        boolean valido;
        if ("APP".equalsIgnoreCase(usuario.getTipoDoisFatores())) {
            valido = totpService.validarCodigo(usuario.getSegredoTotp(), codigoInformado);
        } else {
            valido = usuario.getCodigo2Fa() != null && MessageDigest.isEqual(
                    codigoInformado.getBytes(StandardCharsets.UTF_8),
                    usuario.getCodigo2Fa().getBytes(StandardCharsets.UTF_8)
            );
        }

        if (!valido) {
            usuario.incrementarTentativa2Fa();
            if (usuario.getTentativas2Fa() >= MAX_TENTATIVAS_2FA) {
                usuario.limparDesafio2Fa();
                usuarioRepository.save(usuario);
                throw new BadCredentialsException("Muitas tentativas incorretas. Desafio cancelado — faça login novamente.");
            }
            usuarioRepository.save(usuario);
            throw new BadCredentialsException("Código de verificação 2FA inválido.");
        }

        usuario.limparDesafio2Fa();
        usuarioRepository.save(usuario);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "LOGIN_2FA_SUCESSO", "2FA validado");

        String token = tokenService.gerarToken(usuario);
        return paraAuthResponse(token, usuario);
    }

    @Transactional
    public UsuarioResponseDTO ativar2FaEmail(Configurar2FaSenhaDTO dto) {
        Usuario usuario = carregarUsuarioAutenticadoDoBanco();
        validarSenhaAtual(dto.senhaAtual(), usuario);
        usuario.ativar2FaEmail();
        usuario.incrementarTokenVersion();
        usuarioRepository.save(usuario);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "2FA_ATIVADO", "Tipo EMAIL");
        return paraUsuarioResponse(usuario);
    }

    @Transactional
    public IniciarTotpResponseDTO iniciarConfiguracaoTotp() {
        Usuario usuario = carregarUsuarioAutenticadoDoBanco();
        String segredo = totpService.gerarSegredoBase32();
        usuario.prepararTotpPendente(segredo);
        usuarioRepository.save(usuario);
        String otpauthUri = totpService.gerarOtpAuthUri(usuario.getEmail(), segredo);
        return new IniciarTotpResponseDTO(segredo, otpauthUri, "FinancialFamily");
    }

    @Transactional
    public UsuarioResponseDTO confirmarConfiguracaoTotp(ConfirmarTotpDTO dto) {
        Usuario usuario = carregarUsuarioAutenticadoDoBanco();
        validarSenhaAtual(dto.senhaAtual(), usuario);

        if (usuario.getSegredoTotpPendente() == null || usuario.getSegredoTotpPendente().isBlank()) {
            throw new IllegalArgumentException("Inicie primeiro a geração da chave do aplicativo autenticador.");
        }

        if (!totpService.validarCodigo(usuario.getSegredoTotpPendente(), dto.codigo().trim())) {
            throw new IllegalArgumentException("Código do aplicativo autenticador inválido. Confira o código de 6 dígitos e tente novamente.");
        }

        usuario.confirmarTotp();
        usuario.incrementarTokenVersion();
        usuarioRepository.save(usuario);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "2FA_ATIVADO", "Tipo APP TOTP");
        return paraUsuarioResponse(usuario);
    }

    @Transactional
    public UsuarioResponseDTO desativar2Fa(Configurar2FaSenhaDTO dto) {
        Usuario usuario = carregarUsuarioAutenticadoDoBanco();
        validarSenhaAtual(dto.senhaAtual(), usuario);
        usuario.desativar2Fa();
        usuario.incrementarTokenVersion();
        usuarioRepository.save(usuario);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "2FA_DESATIVADO", "Segundo fator removido");
        return paraUsuarioResponse(usuario);
    }

    @Transactional
    public void encerrarSessaoAtual() {
        Usuario autenticado = obterUsuarioAutenticado();
        if (autenticado == null) {
            return;
        }
        Usuario usuario = usuarioRepository.findById(autenticado.getId()).orElse(autenticado);
        usuario.incrementarTokenVersion();
        usuarioRepository.save(usuario);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "LOGOUT", "Sessão encerrada com revogação de JWT");
    }

    public AuthResponseDTO obterSessaoAtualComToken() {
        Usuario usuario = carregarUsuarioAutenticadoDoBanco();
        String token = tokenService.gerarToken(usuario);
        return paraAuthResponse(token, usuario);
    }

    public UsuarioResponseDTO obterPerfilAtual() {
        Usuario usuario = carregarUsuarioAutenticadoDoBanco();
        return paraUsuarioResponse(usuario);
    }

    private Usuario carregarUsuarioAutenticadoDoBanco() {
        Usuario autenticado = exigirUsuarioAutenticado();
        return usuarioRepository.findById(autenticado.getId()).orElse(autenticado);
    }

    private void validarSenhaAtual(String senhaInformada, Usuario usuario) {
        if (!passwordEncoder.matches(senhaInformada, usuario.getSenha())) {
            throw new BadCredentialsException("A senha atual informada está incorreta");
        }
    }

    public static boolean isContaProEfetiva(Usuario usuario, String ownerEmailConfigurado) {
        if (usuario == null || !Boolean.TRUE.equals(usuario.getEmailVerificado())) {
            return false;
        }
        if (usuario.isPro()) {
            return true;
        }
        return isDonoOpenFinance(usuario, ownerEmailConfigurado);
    }

    public static boolean isDonoOpenFinance(Usuario usuario, String ownerEmailConfigurado) {
        if (usuario == null || !Boolean.TRUE.equals(usuario.getEmailVerificado())) {
            return false;
        }
        return ownerEmailConfigurado != null && !ownerEmailConfigurado.isBlank()
                && usuario.getEmail() != null
                && usuario.getEmail().trim().equalsIgnoreCase(ownerEmailConfigurado.trim());
    }

    private UsuarioResponseDTO paraUsuarioResponse(Usuario usuario) {
        String planoEfetivo = isContaProEfetiva(usuario, pluggyAllowedEmail) ? "PRO" : "FREE";
        return new UsuarioResponseDTO(
                usuario.getId(),
                usuario.getNome(),
                usuario.getEmail(),
                usuario.getEmailVerificado(),
                usuario.getFotoPerfil(),
                usuario.getTelefone(),
                usuario.getEmailRecuperacao(),
                Boolean.TRUE.equals(usuario.getDoisFatoresAtivo()),
                usuario.getTipoDoisFatores(),
                planoEfetivo
        );
    }

    @Transactional
    public AuthResponseDTO atualizarPerfil(AtualizarPerfilDTO dto) {
        Usuario autenticado = exigirUsuarioAutenticado();
        Usuario usuario = usuarioRepository.findById(autenticado.getId())
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado"));

        usuario.atualizarNome(dto.nome());

        String novoEmailPendente = null;
        if (dto.email() != null && !dto.email().isBlank()) {
            String novoEmail = dto.email().trim().toLowerCase();
            if (!novoEmail.equals(usuario.getEmail())) {
                if (usuarioRepository.existsByEmail(novoEmail)
                        || usuarioRepository.findByEmailPendenteIgnoreCase(novoEmail).filter(u -> !u.getId().equals(usuario.getId())).isPresent()) {
                    throw new IllegalArgumentException("Este e-mail já está em uso por outra conta");
                }
                novoEmailPendente = novoEmail;
            }
        }

        if (dto.fotoPerfil() != null) {
            if (dto.fotoPerfil().isBlank() || "REMOVER".equals(dto.fotoPerfil())) {
                usuario.atualizarFotoPerfil(null);
            } else {
                String fotoLimpa = dto.fotoPerfil().trim();
                if (fotoLimpa.length() > MAX_FOTO_BASE64_LEN) {
                    throw new IllegalArgumentException("A imagem selecionada é muito grande. Escolha uma foto menor.");
                }
                if (!FOTO_PERFIL_PATTERN.matcher(fotoLimpa).matches()) {
                    throw new IllegalArgumentException("Formato de imagem inválido. Envie apenas PNG, JPEG ou WEBP.");
                }
                usuario.atualizarFotoPerfil(fotoLimpa);
            }
        }

        if (dto.telefone() != null) {
            usuario.atualizarTelefone(dto.telefone());
        }

        if (dto.emailRecuperacao() != null) {
            String recLimpo = dto.emailRecuperacao().trim().toLowerCase();
            if (!recLimpo.isBlank() && recLimpo.equals(usuario.getEmail())) {
                throw new IllegalArgumentException("O e-mail de recuperação deve ser diferente do e-mail principal");
            }
            usuario.atualizarEmailRecuperacao(recLimpo);
        }

        if (novoEmailPendente != null) {
            String codigo = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
            usuario.definirEmailPendente(novoEmailPendente, codigo, LocalDateTime.now().plusMinutes(MINUTOS_EXPIRACAO_CODIGO));
            usuarioRepository.save(usuario);
            emailService.enviarCodigoVerificacao(novoEmailPendente, usuario.getNome(), codigo);
            registrarAuditoria(usuario.getId(), usuario.getEmail(), "EMAIL_TROCA_SOLICITADA", "Novo e-mail pendente de confirmação");
            return new AuthResponseDTO(null, usuario.getId(), usuario.getNome(), novoEmailPendente, usuario.getFotoPerfil());
        }

        Usuario salvo = usuarioRepository.save(usuario);
        String novoToken = tokenService.gerarToken(salvo);

        return paraAuthResponse(novoToken, salvo);
    }

    @Transactional
    public void alterarSenha(AlterarSenhaDTO dto) {
        Usuario autenticado = exigirUsuarioAutenticado();
        Usuario usuario = usuarioRepository.findById(autenticado.getId())
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado"));

        if (!passwordEncoder.matches(dto.senhaAtual(), usuario.getSenha())) {
            throw new BadCredentialsException("A senha atual informada está incorreta");
        }

        ValidadorSenha.validarForcaEConfirmacao(dto.novaSenha(), dto.confirmacaoNovaSenha());

        usuario.atualizarSenha(passwordEncoder.encode(dto.novaSenha()));
        usuario.incrementarTokenVersion();
        usuarioRepository.save(usuario);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "TROCA_SENHA", "Senha alterada pelo usuário");
    }

    @Transactional
    public void excluirMinhaConta() {
        Usuario autenticado = exigirUsuarioAutenticado();
        registrarAuditoria(autenticado.getId(), autenticado.getEmail(), "EXCLUSAO_CONTA", "Titular solicitou exclusão permanente");
        usuarioRepository.deleteById(autenticado.getId());
    }

    @Transactional
    public EsqueciSenhaResponseDTO solicitarRecuperacaoSenha(EsqueciSenhaRequestDTO dto, String baseUrl) {
        String canal = dto.canal().trim().toUpperCase();
        String identificador = dto.identificador().trim();

        Usuario usuario = switch (canal) {
            case "EMAIL" -> usuarioRepository.findByEmailIgnoreCase(identificador).orElse(null);
            case "EMAIL_RECUPERACAO" -> usuarioRepository.findByEmailRecuperacaoIgnoreCase(identificador).orElse(null);
            case "TELEFONE" -> buscarUsuarioPorTelefone(identificador);
            default -> throw new IllegalArgumentException("Canal de recuperação inválido. Use EMAIL, EMAIL_RECUPERACAO ou TELEFONE.");
        };

        String mensagemGenerica = "Se os dados informados estiverem cadastrados, enviaremos o código ou link de recuperação para o canal vinculado à conta.";
        if (usuario == null) {
            if ("TELEFONE".equals(canal)) {
                log.info("Recuperação de senha por TELEFONE sem correspondência na base");
            }
            return new EsqueciSenhaResponseDTO(mensagemGenerica, false, false);
        }

        String baseLimpa = (baseUrl != null && !baseUrl.isBlank()) ? baseUrl.replaceAll("/+$", "") : "";

        if ("TELEFONE".equals(canal)) {
            String codigoSms = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
            usuario.definirTokenRecuperacao(codigoSms, LocalDateTime.now().plusMinutes(MINUTOS_EXPIRACAO_CODIGO));
            usuarioRepository.save(usuario);

            boolean smsEnviado = emailService.enviarSmsCodigoRecuperacao(usuario.getTelefone(), codigoSms);
            if (smsEnviado) {
                registrarAuditoria(usuario.getId(), usuario.getEmail(), "RESET_SOLICITADO", "Canal TELEFONE SMS");
                return new EsqueciSenhaResponseDTO(
                        "Enviamos um código de 6 dígitos via SMS para o telefone cadastrado.",
                        false,
                        true
                );
            }

            String tokenFallback = UUID.randomUUID().toString();
            usuario.definirTokenRecuperacao(tokenFallback, LocalDateTime.now().plusMinutes(MINUTOS_EXPIRACAO_RECUPERACAO));
            usuarioRepository.save(usuario);

            String emailFallback = (usuario.getEmailRecuperacao() != null && !usuario.getEmailRecuperacao().isBlank())
                    ? usuario.getEmailRecuperacao()
                    : usuario.getEmail();
            String linkFallback = baseLimpa + "/#resetToken=" + tokenFallback;
            boolean emailEnviado = emailService.enviarLinkRecuperacaoSenha(emailFallback, usuario.getNome(), linkFallback, tokenFallback);
            registrarAuditoria(usuario.getId(), usuario.getEmail(), "RESET_SOLICITADO", "Canal TELEFONE fallback EMAIL");
            return new EsqueciSenhaResponseDTO(
                    "SMS indisponível no provedor no momento; enviamos o link de recuperação para o seu e-mail vinculado.",
                    emailEnviado,
                    false
            );
        }

        String token = UUID.randomUUID().toString();
        usuario.definirTokenRecuperacao(token, LocalDateTime.now().plusMinutes(MINUTOS_EXPIRACAO_RECUPERACAO));
        usuarioRepository.save(usuario);

        String emailDestino = "EMAIL_RECUPERACAO".equals(canal)
                ? usuario.getEmailRecuperacao()
                : usuario.getEmail();

        String linkRecuperacao = baseLimpa + "/#resetToken=" + token;
        boolean enviado = emailService.enviarLinkRecuperacaoSenha(emailDestino, usuario.getNome(), linkRecuperacao, token);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "RESET_SOLICITADO", "Canal " + canal);
        return new EsqueciSenhaResponseDTO(mensagemGenerica, enviado, false);
    }

    @Transactional(dontRollbackOn = IllegalArgumentException.class)
    public void redefinirSenha(RedefinirSenhaRequestDTO dto) {
        String tokenLimpo = dto.token().trim();
        boolean ehCodigoSms = tokenLimpo.matches("\\d{6}");

        Usuario usuario;
        if (ehCodigoSms) {
            if (dto.identificador() == null || dto.identificador().isBlank()) {
                throw new IllegalArgumentException("Informe o telefone ou e-mail da conta para validar o código SMS de 6 dígitos.");
            }
            String idLimpo = dto.identificador().trim();
            usuario = usuarioRepository.findByEmailIgnoreCase(idLimpo)
                    .or(() -> usuarioRepository.findByEmailRecuperacaoIgnoreCase(idLimpo))
                    .orElseGet(() -> buscarUsuarioPorTelefone(idLimpo));
            if (usuario == null) {
                throw new IllegalArgumentException("Código de recuperação inválido ou expirado.");
            }
        } else {
            usuario = usuarioRepository.findByTokenRecuperacao(tokenLimpo)
                    .orElseThrow(() -> new IllegalArgumentException("Token de recuperação inválido ou já utilizado."));
        }

        if (usuario.getTokenRecuperacao() == null || usuario.getTokenRecuperacaoExpiracao() == null
                || LocalDateTime.now().isAfter(usuario.getTokenRecuperacaoExpiracao())) {
            usuario.limparTokenRecuperacao();
            usuarioRepository.save(usuario);
            throw new IllegalArgumentException("O link de recuperação expirou. Solicite uma nova recuperação de senha.");
        }

        int tentativasAtuais = usuario.getTentativasRecuperacao() == null ? 0 : usuario.getTentativasRecuperacao();
        if (tentativasAtuais >= MAX_TENTATIVAS_RECUPERACAO) {
            usuario.limparTokenRecuperacao();
            usuarioRepository.save(usuario);
            throw new IllegalArgumentException("Muitas tentativas incorretas. Solicite um novo código de recuperação.");
        }

        boolean valido = MessageDigest.isEqual(
                tokenLimpo.getBytes(StandardCharsets.UTF_8),
                usuario.getTokenRecuperacao().getBytes(StandardCharsets.UTF_8)
        );
        if (!valido) {
            usuario.incrementarTentativaRecuperacao();
            if (usuario.getTentativasRecuperacao() >= MAX_TENTATIVAS_RECUPERACAO) {
                usuario.limparTokenRecuperacao();
                usuarioRepository.save(usuario);
                throw new IllegalArgumentException("Muitas tentativas incorretas. Código invalidado — solicite um novo código.");
            }
            usuarioRepository.save(usuario);
            throw new IllegalArgumentException("Código de recuperação inválido.");
        }

        ValidadorSenha.validarForcaEConfirmacao(dto.novaSenha(), dto.confirmacaoNovaSenha());
        usuario.atualizarSenha(passwordEncoder.encode(dto.novaSenha()));
        usuario.limparTokenRecuperacao();
        usuario.incrementarTokenVersion();
        usuarioRepository.save(usuario);
        registrarAuditoria(usuario.getId(), usuario.getEmail(), "RESET_SENHA", "Senha redefinida com token/código");
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "America/Sao_Paulo")
    @Transactional
    public void limparCadastrosNaoVerificadosExpirados() {
        LocalDateTime limite = LocalDateTime.now().minusDays(DIAS_RETENCAO_NAO_VERIFICADO);
        long removidos = usuarioRepository.deleteByEmailVerificadoFalseAndCriadoEmBefore(limite);
        if (removidos > 0) {
            log.info("Retenção LGPD: {} conta(s) não verificada(s) há mais de {} dias removida(s).", removidos, DIAS_RETENCAO_NAO_VERIFICADO);
        }
    }

    private void registrarAuditoria(Long usuarioId, String email, String evento, String detalhes) {
        if (auditoriaService != null) {
            auditoriaService.registrarEvento(usuarioId, email, evento, detalhes);
        }
    }

    private AuthResponseDTO paraAuthResponse(String token, Usuario usuario) {
        return new AuthResponseDTO(
                token,
                usuario.getId(),
                usuario.getNome(),
                usuario.getEmail(),
                usuario.getFotoPerfil()
        );
    }

    private CadastroResponseDTO gerarEEnviarCodigo(Usuario usuario, String emailDestino) {
        String codigo = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        LocalDateTime expiracao = LocalDateTime.now().plusMinutes(MINUTOS_EXPIRACAO_CODIGO);

        usuario.definirCodigoVerificacao(codigo, expiracao);
        usuarioRepository.save(usuario);

        boolean enviado = emailService.enviarCodigoVerificacao(
                emailDestino,
                usuario.getNome(),
                codigo
        );

        String mensagem = enviado
                ? "Enviamos um código de verificação de 6 dígitos para o seu e-mail."
                : "Cadastro salvo, mas houve falha ao enviar o e-mail de verificação no provedor. Tente reenviar ou verifique a configuração do servidor.";

        return new CadastroResponseDTO(
                mensagem,
                emailDestino,
                true,
                enviado,
                null
        );
    }

    private Usuario buscarUsuarioPorTelefone(String identificador) {
        String digitos = identificador.replaceAll("\\D", "");
        if (digitos.isBlank()) {
            return null;
        }
        Optional<Usuario> exato = usuarioRepository.findByTelefone(digitos);
        if (exato.isPresent()) {
            return exato.get();
        }
        if (digitos.startsWith("55") && (digitos.length() == 12 || digitos.length() == 13)) {
            return usuarioRepository.findByTelefone(digitos.substring(2)).orElse(null);
        }
        if (digitos.length() == 10 || digitos.length() == 11) {
            return usuarioRepository.findByTelefone("55" + digitos).orElse(null);
        }
        return null;
    }

    private Usuario exigirUsuarioAutenticado() {
        Usuario usuario = obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        return usuario;
    }

    public static Usuario obterUsuarioAutenticado() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Usuario usuario) {
            return usuario;
        }
        return null;
    }
}

# Relatório de Auditoria de Segurança (AppSec) e LGPD — FinancialFamily

**Data da Auditoria Inicial:** 04/12/2026  
**Data da Reavaliação Pós-Correções:** 04/12/2026  
**Escopo:** Auditoria estática completa, implementação dos 10 blocos de correção e verificação automatizada local (`./mvnw test` com 177 testes e validação ESM dos 7 módulos JS).  
**Limitação registrada:** O perfil `security-audit` (`dependency-check-maven`) foi adicionado ao `pom.xml`, porém o scan online na base NVD não foi executado neste ambiente local sem chave de API NVD configurada.

---

## Resumo Executivo & Reavaliação da Nota

| Marco | Nota Geral (0 a 10) | Situação |
| :--- | :---: | :--- |
| **Auditoria Inicial (Pré-correções)** | **5,2 / 10** | 1 achado Crítico, 4 Altos, 6 Médios, 1 Baixo e 5 lacunas LGPD |
| **Reavaliação Final (Pós-10 correções)** | **9,2 / 10** | **0 achados Críticos, 0 Altos e 0 Médios pendentes no código** |

**Por que a nota subiu para 9,2 / 10 (e o que explica os 0,8 pontos restantes):**
Todas as vulnerabilidades de código e arquitetura apontadas nos itens 1 a 10 foram corrigidas e cobertas por testes automatizados (`177` testes Maven passando, `0` falhas; sintaxe ESM `v=5.5` validada). Os 0,8 pontos descontados refletem exclusivamente itens operacionais fora do código-fonte:
1. Executar `./mvnw -Psecurity-audit dependency-check:check` em CI/pipeline com `NVD_API_KEY`;
2. Preencher `BACKUP_ENCRYPTION_KEY`, `APP_PUBLIC_BASE_URL` e e-mail nominal do DPO no ambiente de produção da VPS;
3. Limpeza opcional de commits antigos do Git (`8148d33`) que carregavam a chave JWT padrão anterior (já rejeitada em runtime pelo `TokenService`).

---

## Fase 0 — Mapa do Projeto (Resumo)

- **Stack & Deploy:** Java 25, Spring Boot 4.0.3 (`webmvc`, `data-jpa`, `security`, `validation`, `mail`, `springdoc`), Flyway + PostgreSQL 18 (`V1`–`V22`), HTML/CSS/Vanilla JS (PWA) em container Docker não-root (`Dockerfile`) atrás de Caddy (`docker-compose.yml`).
- **Autenticação & Acesso:** JWT HMAC-SHA256 stateless com claim `tv` (`tokenVersion` revogável), cookie opcional `ff_session` (`HttpOnly`, `SameSite=Lax`, `Secure` em HTTPS) protegido contra CSRF via `X-FF-Client` + `Origin`, BCrypt, 2FA (E-mail ou TOTP RFC 6238) e `RateLimitFilter` por IP.
- **Serviços Externos:** Brevo HTTPS API / SMTP (`EmailService`), Pluggy Open Finance restrito a `PLUGGY_ALLOWED_EMAIL` (`PluggyOpenFinanceService`), Google Gemini API com `systemInstruction` isolada (`ConsultorIaService`), BCB / Tesouro Direto / Brapi / Yahoo (`MercadoDadosService`), Telegram Bot API e ponte Meta WhatsApp Cloud API (`MensageriaService`).
- **Dados Pessoais (`V1`–`V22`):** `usuario` (`nome`, `email`, `email_pendente`, `senha`, `telefone`, `email_recuperacao`, `foto_perfil`, `segredo_totp`, `token_version`, `termos_aceitos_em`, `versao_termos_aceita`), `membro_familia`, `mensageria_vinculo`, `auditoria_seguranca` e lançamentos vinculados (`despesas`, `saldos`, `orcamento_categoria`, `meta_financeira`, `transacao_importada`, `estrategia_carteira`).

---

## Tabela de Achados — Antes vs. Depois das 10 Correções

| Item | Título | Gravidade Original | Status Pós-Correção | Onde foi corrigido (`arquivo:linha`) | Evidência de Verificação |
| :--- | :--- | :---: | :---: | :--- | :--- |
| **8 / 10** | **Bypass de autenticação e 2FA em `/auth/verificar-email`** | **Crítico** | **Corrigido** | `AuthService.java:91-97` | `AuthServiceTest.deveBloquearBypassJwtAoVerificarEmailDeContaJaVerificada` rejeita conta já verificada e nunca gera JWT. |
| **6 / 8 / 28** | **Vazamento Cross-Tenant no Open Finance para contas PRO** | **Alto** | **Corrigido** | `AuthService.java:368-375`<br>`PluggyOpenFinanceService.java:886-891`<br>`MensageriaService.java:371` | `PluggyOpenFinanceServiceTest` e `MensageriaServiceTest` comprovam bloqueio de contas PRO diferentes de `pluggyAllowedEmail`. |
| **10 / 27** | **Password Reset Poisoning via `Origin`/`Host` em `/auth/esqueci-senha`** | **Alto** | **Corrigido** | `AuthController.java:181-218`<br>`application.properties:29-30` | `AuthControllerTest.deveIgnorarHeaderOriginMaliciosoNoEsqueciSenha` comprova uso exclusivo da allowlist/`APP_PUBLIC_BASE_URL`. |
| **9** | **Código SMS de 6 dígitos sem limite de tentativas nem vínculo de conta** | **Alto** | **Corrigido** | `AuthService.java:537-613`<br>`RedefinirSenhaRequestDTO.java`<br>`V22__security_and_lgpd_hardening.sql` | `AuthServiceTest.deveLimitarTentativasEExigirIdentificadorNoCodigoSms` valida exigência de identificador e bloqueio na 5ª tentativa. |
| **22 / 27** | **Tokens, códigos OTP/2FA e PII em texto puro nos logs** | **Alto** | **Corrigido** | `EmailService.java:76-306`<br>`AuditoriaSegurancaService.java:30-48` | Logs de código/token/link removidos e e-mails/telefones mascarados (`ma***@...`, `***8888`). |
| **7 / 8** | **Troca de e-mail imediata e sobrescrita de conta pendente em `/auth/registrar`** | **Médio** | **Corrigido** | `AuthService.java:68-156,396-460`<br>`Usuario.java:138-153` | `AuthServiceTest.deveExigirReverificacaoAoAlterarEmailNoPerfil` e `deveExigirAceiteTermosEBloquearSobrescritaPendente` validam `emailPendente` e exigência de senha. |
| **10** | **JWT não revogado após logout, troca de senha ou 2FA** | **Médio** | **Corrigido** | `TokenService.java:64-99`<br>`SecurityFilter.java:42-60`<br>`AuthService.java` (`tokenVersion`)<br>`AuthController.java:108-114` | `TokenServiceTest.deveValidarTokenVersionParaRevogacao`, `AuthControllerTest.deveEncerrarSessaoELimparCookieNoLogout` e `SecurityFilterTest`. |
| **10 / 27** | **Armazenamento de JWT em `localStorage` ("Manter conectado")** | **Médio** | **Corrigido** | `AuthController.java:74-114,220-231`<br>`SecurityFilter.java:36-109`<br>`state.js:46-135`, `api.js:11-26`, `main.js` | JWT mantido só em RAM; persistência via cookie `HttpOnly; SameSite=Lax; Secure` (`ff_session`) com proteção anti-CSRF (`SecurityFilterTest`). |
| **18** | **Prompt Injection direto no Consultor IA** | **Médio** | **Corrigido** | `ConsultorIaService.java:103-214` | Separação via `systemInstruction` da API Gemini, tags `<PERGUNTA_USUARIO>` e sanitização testada em `ConsultorIaServiceTest`. |
| **1 / 3 / 4** | **Compose sem `JWT_SECRET` obrigatório e backups em claro** | **Médio** | **Corrigido (código/infra)** | `docker-compose.yml:41`<br>`scripts/backup-db.sh:1-41`<br>`.env.example` | `JWT_SECRET` obrigatório no Compose; `backup-db.sh` aplica `umask 077`, `chmod 600` e AES-256 quando `BACKUP_ENCRYPTION_KEY` definida. |
| **19 / 21** | **HSTS/Permissions-Policy ausentes, CORS legado e scan CVE** | **Médio** | **Corrigido (código)** | `SecurityConfig.java:51-59`<br>`WebConfig.java:14-35`<br>`pom.xml:151-175` | HSTS (`maxAge=31536000`), `Permissions-Policy`, CORS limpo e profile `security-audit` (`dependency-check-maven:12.1.0`) adicionados. |
| **10 / 22 / 28** | **Tokens em query string, Telegram sem expiração/unicidade e limites numéricos** | **Baixo** | **Corrigido** | `AuthService.java:546,563`<br>`MensageriaVinculo.java:49-65`<br>`MensageriaService.java:188-295`<br>`InvestimentosService.java:218`<br>`main.js` | Uso de fragmento `#resetToken=`/`#convite=`, TTL de 15 min e unicidade de `chat_id` no Telegram, teto `999999999.99` validados em `MensageriaServiceTest`. |

---

## Fase 6 — Checklist LGPD Reavaliado (Itens 23 a 31)

| Item | Requisito LGPD | Status Atual | Evidência Pós-Correções |
| :---: | :--- | :---: | :--- |
| **23** | **Minimização** | **Atende** | Coleta mínima (sem CPF/cartão); Open Finance estrito ao dono (`isDonoOpenFinance`); logs mascarados sem PII/segredos. |
| **24** | **Base legal e consentimento** | **Atende** | Aceite obrigatório dos Termos/Privacidade no cadastro (`#regAceiteTermos`) registrado em `usuario.termos_aceitos_em` e `versao_termos_aceita` (`2026-12`); cookies opcionais em opt-in explícito. |
| **25** | **Política de privacidade e termos** | **Atende** | `privacidade.html` e `termos.html` (versão `2026-12`) atualizados com Gemini, Pluggy, Brevo, Telegram/WhatsApp, Google Fonts, retenção, portabilidade, incidentes e papel do DPO. |
| **26** | **Direitos do titular (art. 18)** | **Atende** | Acesso (`GET /auth/me`), correção (`PUT /auth/perfil`), exclusão definitiva (`DELETE /auth/conta`) e **portabilidade em JSON** (`GET /auth/exportar-dados` + botão `#btnExportarMeusDados` em Minha Conta). |
| **27** | **Proteção dos dados pessoais** | **Atende** | BCrypt, JWT revogável por `tokenVersion`, cookie `HttpOnly`, 2FA, lockouts (login, verificação e recuperação SMS), headers CSP/HSTS/`Permissions-Policy`, backups com suporte a AES-256 (`BACKUP_ENCRYPTION_KEY`). |
| **28** | **Controle de acesso** | **Atende** | Bypass e vazamento Open Finance eliminados; isolamento por `usuario_id` e papel familiar validados; tokens em fragmento `#`. |
| **29** | **Retenção** | **Atende** | Rotina `@Scheduled` (`AuthService.limparCadastrosNaoVerificadosExpirados`) remove automaticamente cadastros não verificados após 7 dias; backups retidos por 14 dias. |
| **30** | **Incidentes** | **Atende parcialmente** | Tabela `auditoria_seguranca` (`AuditoriaSegurancaService`) registra eventos críticos e `privacidade.html` formaliza comunicação à ANPD/titulares (art. 48); falta apenas playbook operacional humano na VPS. |
| **31** | **Terceiros e transferência internacional** | **Atende** | Todos os operadores externos e transferências internacionais (UE/EUA, art. 33) transparentes em `privacidade.html`. |

---

## O Que Passou na Verificação Final

- **`./mvnw test`**: `177` testes executados, `0` falhas, `0` erros, `0` ignorados (`BUILD SUCCESS`), incluindo `FinancasInvestimentosApplicationTests.contextLoads` (Flyway `V1`–`V22`, Hibernate `validate` e `SecurityFilterChain`).
- **Front-end ESM (`node --experimental-vm-modules`)**: `ALL_7_ESM_V5_5_OK` (todos os 7 módulos JS válidos e cache-busting `?v=5.5` consistente em `index.html`, `styles.css` e JS).
- **Auditoria de logs (`EmailService.java`)**: zero ocorrências de código, token ou link em chamadas `log.*`.

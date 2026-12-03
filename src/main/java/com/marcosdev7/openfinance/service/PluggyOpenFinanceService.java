package com.marcosdev7.openfinance.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.marcosdev7.openfinance.dto.ContaPluggyDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceStatusDTO;
import com.marcosdev7.planejador.dto.ItemImportadoPreviewDTO;
import com.marcosdev7.planejador.repository.TransacaoImportadaRepository;
import com.marcosdev7.planejador.service.ExtratoImportadorService;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class PluggyOpenFinanceService {

    private static final String PLUGGY_API_BASE = "https://api.pluggy.ai";
    private static final Pattern UUID_PATTERN = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final long TOKEN_CACHE_SEGUNDOS = 5_400L; // 90 min (Pluggy expira em 120 min)

    private final TransacaoImportadaRepository transacaoImportadaRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    @Value("${app.pluggy.client-id:}")
    private String pluggyClientId;

    @Value("${app.pluggy.client-secret:}")
    private String pluggyClientSecret;

    @Value("${app.pluggy.allowed-email:}")
    private String pluggyAllowedEmail;

    @Value("${app.pluggy.item-ids:}")
    private String pluggyItemIdsRaw;

    private volatile String cachedApiKey;
    private volatile Instant cachedApiKeyExpiresAt = Instant.EPOCH;

    public OpenFinanceStatusDTO obterStatus() {
        Usuario usuario = exigirUsuarioAutenticado();
        if (!isUsuarioAutorizado(usuario)) {
            return new OpenFinanceStatusDTO(false, 0);
        }
        return new OpenFinanceStatusDTO(true, listarItemIdsConfigurados().size());
    }

    public List<ContaPluggyDTO> listarContasConectadas() {
        Usuario usuario = exigirUsuarioAutenticado();
        exigirAcessoAutorizado(usuario);

        List<String> itemIds = listarItemIdsConfigurados();
        if (itemIds.isEmpty()) {
            throw new IllegalArgumentException("Nenhum itemId configurado em PLUGGY_ITEM_IDS na VPS.");
        }

        String apiKey = obterApiKeyPluggy();
        List<ContaPluggyDTO> contas = new ArrayList<>();

        for (String itemId : itemIds) {
            JsonNode root = executarGetPluggy("/accounts?itemId=" + itemId, apiKey);
            JsonNode results = root.path("results");
            if (!results.isArray()) {
                continue;
            }
            for (JsonNode acc : results) {
                String accId = acc.path("id").asText("");
                if (!UUID_PATTERN.matcher(accId).matches()) {
                    continue;
                }
                String nome = ExtratoImportadorService.sanitizarDescricao(acc.path("name").asText("Conta"));
                String tipo = acc.path("type").asText("BANK");
                String subtipo = acc.path("subtype").asText("");
                BigDecimal saldo = acc.hasNonNull("balance") ? acc.get("balance").decimalValue() : BigDecimal.ZERO;
                contas.add(new ContaPluggyDTO(accId, nome, tipo, subtipo, saldo));
            }
        }
        return contas;
    }

    public List<ItemImportadoPreviewDTO> buscarTransacoesPreview(String accountId, LocalDate de, LocalDate ate) {
        Usuario usuario = exigirUsuarioAutenticado();
        exigirAcessoAutorizado(usuario);

        if (accountId == null || !UUID_PATTERN.matcher(accountId.trim()).matches()) {
            throw new IllegalArgumentException("Identificador de conta Pluggy inválido.");
        }
        String accountIdLimpo = accountId.trim();

        // Impede consultar accountId arbitrário fora dos itens configurados para a conta
        boolean contaPertenceAoUsuario = listarContasConectadas().stream()
                .anyMatch(c -> c.id().equalsIgnoreCase(accountIdLimpo));
        if (!contaPertenceAoUsuario) {
            throw new AccessDeniedException("Conta não vinculada aos itens configurados no servidor.");
        }

        LocalDate dataFim = ate != null ? ate : LocalDate.now();
        LocalDate dataInicio = de != null ? de : dataFim.minusDays(30);
        if (dataInicio.isAfter(dataFim)) {
            throw new IllegalArgumentException("A data inicial deve ser anterior ou igual à data final.");
        }
        if (ChronoUnit.DAYS.between(dataInicio, dataFim) > 90) {
            throw new IllegalArgumentException("O período máximo de sincronização por vez é de 90 dias.");
        }

        String apiKey = obterApiKeyPluggy();
        String path = String.format("/transactions?accountId=%s&from=%s&to=%s&pageSize=200",
                accountIdLimpo, dataInicio, dataFim);
        JsonNode root = executarGetPluggy(path, apiKey);
        JsonNode results = root.path("results");
        if (!results.isArray()) {
            return List.of();
        }

        List<ItemImportadoPreviewDTO> preview = new ArrayList<>();
        for (JsonNode tx : results) {
            String txId = tx.path("id").asText("").trim();
            if (txId.isBlank()) {
                continue;
            }
            if (!tx.hasNonNull("amount")) {
                continue;
            }
            BigDecimal valorBruto = tx.get("amount").decimalValue();
            if (valorBruto.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }

            String dateRaw = tx.path("date").asText("");
            LocalDate dataLanc = dateRaw.length() >= 10 ? LocalDate.parse(dateRaw.substring(0, 10)) : dataFim;
            String descLimpa = ExtratoImportadorService.sanitizarDescricao(tx.path("description").asText("Transação Open Finance"));

            String tipoPluggy = tx.path("type").asText("").toUpperCase(Locale.ROOT);
            boolean isReceita = "CREDIT".equals(tipoPluggy) || (!"DEBIT".equals(tipoPluggy) && valorBruto.compareTo(BigDecimal.ZERO) > 0);
            BigDecimal valorAbs = valorBruto.abs();

            String catPluggy = tx.path("category").asText("");
            String categoriaFinal = ExtratoImportadorService.categorizarAutomaticamente(descLimpa + " " + catPluggy);

            preview.add(new ItemImportadoPreviewDTO(
                    txId,
                    "PLUGGY",
                    descLimpa,
                    valorAbs,
                    isReceita ? "RECEITA" : "DESPESA",
                    dataLanc,
                    categoriaFinal,
                    false
            ));
        }

        List<String> ids = preview.stream().map(ItemImportadoPreviewDTO::externalTxId).toList();
        Set<String> jaImportados = transacaoImportadaRepository.findExistingExternalIds(usuario.getId(), "PLUGGY", ids);

        return preview.stream()
                .map(item -> new ItemImportadoPreviewDTO(
                        item.externalTxId(),
                        item.origem(),
                        item.descricao(),
                        item.valor(),
                        item.tipo(),
                        item.data(),
                        item.categoriaSugerida(),
                        jaImportados.contains(item.externalTxId())
                ))
                .toList();
    }

    protected synchronized String obterApiKeyPluggy() {
        Instant agora = Instant.now();
        if (cachedApiKey != null && agora.isBefore(cachedApiKeyExpiresAt)) {
            return cachedApiKey;
        }

        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "clientId", pluggyClientId.trim(),
                    "clientSecret", pluggyClientSecret.trim()
            ));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(PLUGGY_API_BASE + "/auth"))
                    .timeout(Duration.ofSeconds(10))
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Falha na autenticação Pluggy API (status {})", response.statusCode());
                throw new IllegalStateException("Não foi possível autenticar na API do Open Finance no momento.");
            }

            JsonNode json = objectMapper.readTree(response.body());
            String key = json.path("apiKey").asText("");
            if (key.isBlank()) {
                throw new IllegalStateException("Resposta inválida ao autenticar no Open Finance.");
            }
            cachedApiKey = key;
            cachedApiKeyExpiresAt = agora.plusSeconds(TOKEN_CACHE_SEGUNDOS);
            return key;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro de comunicação ao autenticar na Pluggy: {}", e.getMessage());
            throw new IllegalStateException("Erro ao conectar com o servidor do Open Finance.");
        }
    }

    protected JsonNode executarGetPluggy(String pathRelativo, String apiKey) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(PLUGGY_API_BASE + pathRelativo))
                    .timeout(Duration.ofSeconds(12))
                    .header("accept", "application/json")
                    .header("X-API-KEY", apiKey)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                cachedApiKey = null;
                cachedApiKeyExpiresAt = Instant.EPOCH;
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Pluggy API retornou status {} em {}", response.statusCode(), pathRelativo);
                throw new IllegalStateException("Provedor Open Finance recusou a consulta (status " + response.statusCode() + ").");
            }
            return objectMapper.readTree(response.body());
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro ao consultar Pluggy API ({}): {}", pathRelativo, e.getMessage());
            throw new IllegalStateException("Falha ao buscar dados no Open Finance.");
        }
    }

    private boolean isModuloConfigurado() {
        return pluggyClientId != null && !pluggyClientId.isBlank()
                && pluggyClientSecret != null && !pluggyClientSecret.isBlank()
                && pluggyAllowedEmail != null && !pluggyAllowedEmail.isBlank();
    }

    private boolean isUsuarioAutorizado(Usuario usuario) {
        if (!isModuloConfigurado() || usuario == null || usuario.getEmail() == null) {
            return false;
        }
        if (!Boolean.TRUE.equals(usuario.getEmailVerificado())) {
            return false;
        }
        return usuario.getEmail().trim().equalsIgnoreCase(pluggyAllowedEmail.trim());
    }

    private void exigirAcessoAutorizado(Usuario usuario) {
        if (!isUsuarioAutorizado(usuario)) {
            throw new AccessDeniedException("Integração Open Finance disponível apenas para a conta autorizada.");
        }
    }

    private List<String> listarItemIdsConfigurados() {
        if (pluggyItemIdsRaw == null || pluggyItemIdsRaw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(pluggyItemIdsRaw.split(","))
                .map(String::trim)
                .filter(id -> UUID_PATTERN.matcher(id).matches())
                .distinct()
                .toList();
    }

    private Usuario exigirUsuarioAutenticado() {
        Usuario usuario = AuthService.obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        return usuario;
    }
}

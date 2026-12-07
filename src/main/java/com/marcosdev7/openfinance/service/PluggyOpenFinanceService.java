package com.marcosdev7.openfinance.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.mensageria.service.MensageriaService;
import com.marcosdev7.openfinance.dto.ConexaoPluggyDTO;
import com.marcosdev7.openfinance.dto.ContaPluggyDTO;
import com.marcosdev7.openfinance.dto.InvestimentoPluggyDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceStatusDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceVisaoDTO;
import com.marcosdev7.openfinance.dto.PluggyWebhookEventoDTO;
import com.marcosdev7.openfinance.exception.PluggyIntegrationException;
import com.marcosdev7.planejador.dto.ItemImportadoPreviewDTO;
import com.marcosdev7.planejador.repository.TransacaoImportadaRepository;
import com.marcosdev7.planejador.service.ExtratoImportadorService;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class PluggyOpenFinanceService {

    private static final String PLUGGY_API_BASE = "https://api.pluggy.ai";
    private static final Pattern UUID_PATTERN = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final long TOKEN_CACHE_SEGUNDOS = 5_400L; // 90 min (Pluggy expira em 120 min)
    private static final long VISAO_CACHE_TTL_SEGUNDOS = 300L; // 5 min (invalidado por webhook ou refresh manual)
    private static final long WEBHOOK_TOLERANCIA_SEGUNDOS = 300L;
    private static final int MAX_WEBHOOK_HISTORICO = 20;
    private static final DateTimeFormatter HORA_BR_FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss").withZone(ZoneId.of("America/Sao_Paulo"));
    private static final DateTimeFormatter SYNC_DATA_HORA_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("America/Sao_Paulo"));
    private static final ExecutorService PLUGGY_EXECUTOR = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "ff-pluggy-http");
        t.setDaemon(true);
        return t;
    });

    private final TransacaoImportadaRepository transacaoImportadaRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired(required = false)
    private DespesaRepository despesaRepository;

    @Autowired(required = false)
    private MensageriaService mensageriaService;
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

    @Value("${app.pluggy.webhook-secret:}")
    private String pluggyWebhookSecret;

    @Value("${app.pluggy.webhook-signing-secret:}")
    private String pluggyWebhookSigningSecret;

    private volatile String cachedApiKey;
    private volatile Instant cachedApiKeyExpiresAt = Instant.EPOCH;
    private final Map<Long, CacheVisaoEntry> cacheVisaoPorUsuario = new ConcurrentHashMap<>();
    private final Map<String, String> cacheInstituicaoPorItem = new ConcurrentHashMap<>();
    private final Deque<PluggyWebhookEventoDTO> ultimosWebhooks = new ArrayDeque<>();
    private final Set<String> eventosWebhookProcessados = new LinkedHashSet<>();

    private record CacheVisaoEntry(OpenFinanceVisaoDTO visao, Instant expiraEm) {
        boolean expirado() {
            return Instant.now().isAfter(expiraEm);
        }
    }

    private record ResultadoItemPluggy(
            ConexaoPluggyDTO conexao,
            List<ContaPluggyDTO> contas,
            List<InvestimentoPluggyDTO> investimentos,
            BigDecimal saldoContas,
            BigDecimal faturaCartoes,
            BigDecimal limiteDisponivel,
            BigDecimal investido
    ) {}

    public OpenFinanceStatusDTO obterStatus() {
        Usuario usuario = exigirUsuarioAutenticado();
        if (!isUsuarioAutorizado(usuario)) {
            return new OpenFinanceStatusDTO(false, 0);
        }
        return new OpenFinanceStatusDTO(true, listarItemIdsConfigurados().size());
    }

    public OpenFinanceVisaoDTO obterVisaoCompleta() {
        return obterVisaoCompleta(false);
    }

    public OpenFinanceVisaoDTO obterVisaoCompleta(boolean forcarAtualizacao) {
        Usuario usuario = exigirUsuarioAutenticado();
        exigirAcessoAutorizado(usuario);

        if (!forcarAtualizacao && usuario.getId() != null) {
            CacheVisaoEntry cached = cacheVisaoPorUsuario.get(usuario.getId());
            if (cached != null && !cached.expirado()) {
                return cached.visao();
            }
        }

        List<String> itemIds = listarItemIdsConfigurados();
        if (itemIds.isEmpty()) {
            throw new IllegalArgumentException("Nenhum itemId configurado em PLUGGY_ITEM_IDS na VPS.");
        }

        String apiKey = obterApiKeyPluggy();
        List<CompletableFuture<ResultadoItemPluggy>> futures = itemIds.stream()
                .map(itemId -> CompletableFuture.supplyAsync(() -> consultarItemCompleto(itemId, apiKey), PLUGGY_EXECUTOR))
                .toList();

        List<ConexaoPluggyDTO> conexoes = new ArrayList<>();
        List<ContaPluggyDTO> contas = new ArrayList<>();
        List<InvestimentoPluggyDTO> investimentos = new ArrayList<>();

        BigDecimal totalSaldoContas = BigDecimal.ZERO;
        BigDecimal totalFaturaCartoes = BigDecimal.ZERO;
        BigDecimal totalLimiteDisponivel = BigDecimal.ZERO;
        BigDecimal totalInvestido = BigDecimal.ZERO;

        for (CompletableFuture<ResultadoItemPluggy> future : futures) {
            ResultadoItemPluggy r = future.join();
            conexoes.add(r.conexao());
            contas.addAll(r.contas());
            investimentos.addAll(r.investimentos());
            totalSaldoContas = totalSaldoContas.add(r.saldoContas());
            totalFaturaCartoes = totalFaturaCartoes.add(r.faturaCartoes());
            totalLimiteDisponivel = totalLimiteDisponivel.add(r.limiteDisponivel());
            totalInvestido = totalInvestido.add(r.investido());
        }

        investimentos.sort(Comparator.comparing(
                InvestimentoPluggyDTO::saldo,
                Comparator.nullsLast(Comparator.reverseOrder())
        ));

        OpenFinanceVisaoDTO visao = new OpenFinanceVisaoDTO(
                conexoes,
                contas,
                investimentos,
                totalSaldoContas,
                totalFaturaCartoes,
                totalLimiteDisponivel,
                totalInvestido,
                listarUltimosWebhooks()
        );
        if (usuario.getId() != null) {
            cacheVisaoPorUsuario.put(usuario.getId(), new CacheVisaoEntry(visao, Instant.now().plusSeconds(VISAO_CACHE_TTL_SEGUNDOS)));
        }
        return visao;
    }

    private ResultadoItemPluggy consultarItemCompleto(String itemId, String apiKey) {
        String connectorNome = "";
        String status = "DESCONHECIDO";
        String executionStatus = "";
        String ultimoSync = "";
        String detalheErro = null;
        List<ContaPluggyDTO> contasDoItem = new ArrayList<>();
        List<InvestimentoPluggyDTO> investimentosDoItem = new ArrayList<>();
        List<String> pistasBanco = new ArrayList<>();

        BigDecimal totalSaldoContas = BigDecimal.ZERO;
        BigDecimal totalFaturaCartoes = BigDecimal.ZERO;
        BigDecimal totalLimiteDisponivel = BigDecimal.ZERO;
        BigDecimal totalInvestido = BigDecimal.ZERO;

        try {
            JsonNode itemNode = executarGetPluggyOpcional("/items/" + itemId, apiKey);
            if (itemNode != null) {
                connectorNome = itemNode.path("connector").path("name").asText("").trim();
                if (!connectorNome.isBlank()) {
                    pistasBanco.add(connectorNome);
                }
                status = itemNode.path("status").asText("DESCONHECIDO");
                executionStatus = itemNode.path("executionStatus").asText("");
                String updRaw = itemNode.path("lastUpdatedAt").asText("");
                ultimoSync = formatarDataHoraSync(updRaw);
                String errMsg = itemNode.path("error").path("message").asText("").trim();
                if (!errMsg.isBlank()) {
                    detalheErro = ExtratoImportadorService.sanitizarDescricao(errMsg);
                }
            }

            JsonNode accRoot = executarGetPluggy("/accounts?itemId=" + itemId, apiKey);
            JsonNode accResults = accRoot.path("results");
            if (accResults.isArray()) {
                for (JsonNode acc : accResults) {
                    String accId = acc.path("id").asText("");
                    if (!UUID_PATTERN.matcher(accId).matches()) {
                        continue;
                    }
                    String instAcc = acc.path("bankData").path("institutionName").asText("").trim();
                    if (!instAcc.isBlank()) pistasBanco.add(instAcc);
                    String rawName = acc.path("name").asText("").trim();
                    String rawMarketing = acc.path("marketingName").asText("").trim();
                    if (!rawName.isBlank()) pistasBanco.add(rawName);
                    if (!rawMarketing.isBlank()) pistasBanco.add(rawMarketing);

                    String nomeBruto = !rawMarketing.isBlank() ? rawMarketing : (!rawName.isBlank() ? rawName : "Conta");
                    String nome = ExtratoImportadorService.sanitizarDescricao(nomeBruto);
                    String tipo = acc.path("type").asText("BANK");
                    String subtipo = acc.path("subtype").asText("");
                    BigDecimal saldo = acc.hasNonNull("balance") ? acc.get("balance").decimalValue() : BigDecimal.ZERO;

                    JsonNode creditData = acc.path("creditData");
                    BigDecimal limiteCredito = creditData.hasNonNull("creditLimit") ? creditData.get("creditLimit").decimalValue() : null;
                    BigDecimal limiteDisp = creditData.hasNonNull("availableCreditLimit") ? creditData.get("availableCreditLimit").decimalValue() : null;
                    LocalDate vencFatura = parsearDataSegura(creditData.path("balanceDueDate").asText(""), null);

                    if ("CREDIT".equalsIgnoreCase(tipo)) {
                        totalFaturaCartoes = totalFaturaCartoes.add(saldo.abs());
                        if (limiteDisp != null) {
                            totalLimiteDisponivel = totalLimiteDisponivel.add(limiteDisp);
                        }
                    } else {
                        totalSaldoContas = totalSaldoContas.add(saldo);
                    }

                    contasDoItem.add(new ContaPluggyDTO(accId, nome, tipo, subtipo, saldo, null, limiteCredito, limiteDisp, vencFatura));
                }
            }

            JsonNode invRoot = executarGetPluggyOpcional("/investments?itemId=" + itemId, apiKey);
            JsonNode invResults = invRoot != null ? invRoot.path("results") : null;
            if (invResults != null && invResults.isArray()) {
                for (JsonNode inv : invResults) {
                    String invId = inv.path("id").asText("");
                    if (invId.isBlank()) {
                        continue;
                    }
                    String instInv = inv.path("institution").path("name").asText("").trim();
                    String issuerInv = inv.path("issuer").asText("").trim();
                    if (!instInv.isBlank()) pistasBanco.add(instInv);
                    if (!issuerInv.isBlank()) pistasBanco.add(issuerInv);

                    String nomeInv = ExtratoImportadorService.sanitizarDescricao(inv.path("name").asText("Investimento"));
                    String codigoInv = ExtratoImportadorService.sanitizarDescricao(inv.path("code").asText(""))
                            .trim()
                            .toUpperCase(Locale.ROOT);
                    if (!codigoInv.isBlank() && !nomeInv.toUpperCase(Locale.ROOT).contains(codigoInv)) {
                        nomeInv = "Investimento".equalsIgnoreCase(nomeInv) ? codigoInv : codigoInv + " · " + nomeInv;
                    }
                    pistasBanco.add(nomeInv);
                    String tipoInv = inv.path("type").asText("FIXED_INCOME");
                    String subtipoInv = inv.path("subtype").asText("");
                    BigDecimal saldoInv = inv.hasNonNull("balance") ? inv.get("balance").decimalValue() : BigDecimal.ZERO;
                    BigDecimal rendimento = inv.hasNonNull("amountProfit") ? inv.get("amountProfit").decimalValue() : null;
                    BigDecimal taxaAnual = inv.hasNonNull("annualRate") ? inv.get("annualRate").decimalValue() : null;
                    LocalDate vencInv = parsearDataSegura(inv.path("dueDate").asText(""), null);

                    totalInvestido = totalInvestido.add(saldoInv);
                    investimentosDoItem.add(new InvestimentoPluggyDTO(invId, nomeInv, tipoInv, subtipoInv, null, saldoInv, rendimento, taxaAnual, vencInv));
                }
            }
        } catch (PluggyIntegrationException e) {
            status = "ERRO";
            detalheErro = e.getMessage();
            log.warn("Falha parcial ao consultar item Pluggy {}: {}", itemId, e.getMessage());
        }

        String instituicaoReal = resolverInstituicaoReal(connectorNome, pistasBanco);
        cacheInstituicaoPorItem.put(itemId, instituicaoReal);

        List<ContaPluggyDTO> contasFinais = new ArrayList<>(contasDoItem.size());
        for (ContaPluggyDTO c : contasDoItem) {
            String nomeContaLimpo = limparNomeConta(c.nome(), instituicaoReal, c.tipo());
            contasFinais.add(new ContaPluggyDTO(
                    c.id(),
                    nomeContaLimpo,
                    c.tipo(),
                    c.subtipo(),
                    c.saldo(),
                    instituicaoReal,
                    c.limiteCredito(),
                    c.limiteDisponivel(),
                    c.vencimentoFatura()
            ));
        }
        List<InvestimentoPluggyDTO> investimentosFinais = new ArrayList<>(investimentosDoItem.size());
        for (InvestimentoPluggyDTO inv : investimentosDoItem) {
            investimentosFinais.add(new InvestimentoPluggyDTO(
                    inv.id(),
                    inv.nome(),
                    inv.tipo(),
                    inv.subtipo(),
                    instituicaoReal,
                    inv.saldo(),
                    inv.rendimento(),
                    inv.taxaAnual(),
                    inv.vencimento()
            ));
        }

        return new ResultadoItemPluggy(
                new ConexaoPluggyDTO(
                        itemId,
                        instituicaoReal,
                        status,
                        executionStatus,
                        ultimoSync,
                        contasDoItem.size(),
                        investimentosDoItem.size(),
                        detalheErro
                ),
                contasFinais,
                investimentosFinais,
                totalSaldoContas,
                totalFaturaCartoes,
                totalLimiteDisponivel,
                totalInvestido
        );
    }

    public OpenFinanceVisaoDTO sincronizarItensNosBancos() {
        Usuario usuario = exigirUsuarioAutenticado();
        exigirAcessoAutorizado(usuario);

        List<String> itemIds = listarItemIdsConfigurados();
        if (itemIds.isEmpty()) {
            throw new IllegalArgumentException("Nenhum itemId configurado em PLUGGY_ITEM_IDS na VPS.");
        }

        String apiKey = obterApiKeyPluggy();
        List<CompletableFuture<Void>> tarefas = itemIds.stream()
                .map(itemId -> CompletableFuture.runAsync(() -> dispararPatchItemPluggy(itemId, apiKey), PLUGGY_EXECUTOR))
                .toList();
        tarefas.forEach(CompletableFuture::join);
        cacheVisaoPorUsuario.clear();
        return obterVisaoCompleta(true);
    }

    protected void dispararPatchItemPluggy(String itemId, String apiKey) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(PLUGGY_API_BASE + "/items/" + itemId))
                    .timeout(Duration.ofSeconds(12))
                    .header("accept", "application/json")
                    .header("content-type", "application/json")
                    .header("X-API-KEY", apiKey)
                    .method("PATCH", HttpRequest.BodyPublishers.ofString("{}"))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("PATCH /items/{} retornou status {}", itemId, response.statusCode());
            }
        } catch (Exception e) {
            log.warn("Falha ao solicitar sincronização do item {}: {}", itemId, e.getMessage());
        }
    }

    private String formatarDataHoraSync(String updRaw) {
        if (updRaw == null || updRaw.isBlank()) {
            return "";
        }
        try {
            return SYNC_DATA_HORA_FMT.format(Instant.parse(updRaw.trim()));
        } catch (Exception e) {
            return updRaw.length() >= 10 ? updRaw.substring(0, 10) : "";
        }
    }

    public List<ContaPluggyDTO> listarContasConectadas() {
        return obterVisaoCompleta().contas();
    }

    public List<ItemImportadoPreviewDTO> buscarTransacoesPreview(String accountId, LocalDate de, LocalDate ate) {
        Usuario usuario = exigirUsuarioAutenticado();
        exigirAcessoAutorizado(usuario);

        if (accountId == null || !UUID_PATTERN.matcher(accountId.trim()).matches()) {
            throw new IllegalArgumentException("Identificador de conta Pluggy inválido.");
        }
        String accountIdLimpo = accountId.trim();

        LocalDate dataFim = ate != null ? ate : LocalDate.now();
        LocalDate dataInicio = de != null ? de : dataFim.minusDays(30);
        if (dataInicio.isAfter(dataFim)) {
            throw new IllegalArgumentException("A data inicial deve ser anterior ou igual à data final.");
        }
        if (ChronoUnit.DAYS.between(dataInicio, dataFim) > 90) {
            throw new IllegalArgumentException("O período máximo de sincronização por vez é de 90 dias.");
        }

        String apiKey = obterApiKeyPluggy();

        // Impede consultar accountId arbitrário fora dos itens configurados para a conta (sem recarregar investimentos)
        if (!verificarContaPertenceAosItens(accountIdLimpo, apiKey)) {
            throw new AccessDeniedException("Conta não vinculada aos itens configurados no servidor.");
        }
        String path = String.format("/v2/transactions?accountId=%s&dateFrom=%s&dateTo=%s",
                accountIdLimpo, dataInicio, dataFim);

        List<ItemImportadoPreviewDTO> preview = new ArrayList<>();
        int paginas = 0;

        while (path != null && paginas < 10 && preview.size() < ExtratoImportadorService.MAX_ITENS_POR_ARQUIVO) {
            paginas++;
            JsonNode root = executarGetPluggy(path, apiKey);
            JsonNode results = root.path("results");
            if (!results.isArray()) {
                break;
            }

            for (JsonNode tx : results) {
                if (preview.size() >= ExtratoImportadorService.MAX_ITENS_POR_ARQUIVO) {
                    break;
                }
                String txId = tx.path("id").asText("").trim();
                if (txId.isBlank() || !tx.hasNonNull("amount")) {
                    continue;
                }
                BigDecimal valorBruto = tx.get("amount").decimalValue();
                if (valorBruto.compareTo(BigDecimal.ZERO) == 0) {
                    continue;
                }

                LocalDate dataLanc = parsearDataSegura(tx.path("date").asText(""), dataFim);
                String descBase = tx.path("description").asText("Transação Open Finance");
                JsonNode ccMeta = tx.path("creditCardMetadata");
                if (ccMeta.isObject() && ccMeta.hasNonNull("totalInstallments") && ccMeta.get("totalInstallments").asInt(1) > 1) {
                    int atual = ccMeta.path("installmentNumber").asInt(1);
                    int total = ccMeta.path("totalInstallments").asInt(1);
                    if (!descBase.contains("/" + total)) {
                        descBase = descBase + " (" + atual + "/" + total + ")";
                    }
                }
                String descLimpa = ExtratoImportadorService.sanitizarDescricao(descBase);

                String tipoPluggy = tx.path("type").asText("").toUpperCase(Locale.ROOT);
                boolean isReceita = "CREDIT".equals(tipoPluggy) || (!"DEBIT".equals(tipoPluggy) && valorBruto.compareTo(BigDecimal.ZERO) > 0);
                BigDecimal valorAbs = valorBruto.abs();

                String catPluggy = tx.path("category").asText("");
                String categoriaFinal = mapearCategoriaPluggy(descLimpa, catPluggy);

                JsonNode paymentData = tx.path("paymentData");
                String contraparte = paymentData.path("receiver").path("name").asText("") + " "
                        + paymentData.path("payer").path("name").asText("");
                String docPayer = paymentData.path("payer").path("documentNumber").path("value").asText("").replaceAll("\\D", "");
                String docReceiver = paymentData.path("receiver").path("documentNumber").path("value").asText("").replaceAll("\\D", "");
                boolean mesmoDocumento = !docPayer.isBlank() && docPayer.equals(docReceiver);
                boolean transfInterna = mesmoDocumento
                        || ExtratoImportadorService.ehTransferenciaPropria(usuario, descLimpa + " " + contraparte);

                preview.add(new ItemImportadoPreviewDTO(
                        txId,
                        "PLUGGY",
                        descLimpa,
                        valorAbs,
                        isReceita ? "RECEITA" : "DESPESA",
                        dataLanc,
                        categoriaFinal,
                        false,
                        transfInterna,
                        null,
                        null
                ));
            }

            String nextRaw = root.path("next").asText("").trim();
            if (nextRaw.isBlank() || "null".equalsIgnoreCase(nextRaw)) {
                path = null;
            } else if (nextRaw.startsWith("?")) {
                path = "/v2/transactions" + nextRaw;
            } else if (nextRaw.startsWith(PLUGGY_API_BASE)) {
                path = nextRaw.substring(PLUGGY_API_BASE.length());
            } else if (nextRaw.startsWith("/")) {
                path = nextRaw;
            } else {
                path = null;
            }
        }

        if (preview.isEmpty()) {
            return List.of();
        }

        List<String> ids = preview.stream().map(ItemImportadoPreviewDTO::externalTxId).toList();
        Set<String> jaImportados = transacaoImportadaRepository.findExistingExternalIds(usuario.getId(), "PLUGGY", ids);
        Map<String, List<Despesa>> cacheDespesas = new HashMap<>();

        return preview.stream()
                .map(item -> {
                    boolean jaImp = jaImportados.contains(item.externalTxId());
                    Long conciliarId = null;
                    String conciliarDesc = null;
                    if (!jaImp && !item.transferenciaInterna() && "DESPESA".equals(item.tipo()) && item.data() != null && despesaRepository != null) {
                        Mes mesItem = Mes.values()[item.data().getMonthValue() - 1];
                        int anoItem = item.data().getYear();
                        List<Despesa> doMes = cacheDespesas.computeIfAbsent(mesItem.name() + "|" + anoItem, k ->
                                Optional.ofNullable(despesaRepository.findByMesAndAnoAndUsuarioId(mesItem, anoItem, usuario.getId())).orElse(List.of())
                        );
                        for (Despesa d : doMes) {
                            if (!Boolean.TRUE.equals(d.getIsPaga()) && d.getValor() != null
                                    && d.getValor().subtract(item.valor()).abs().compareTo(new BigDecimal("0.05")) <= 0) {
                                conciliarId = d.getId();
                                conciliarDesc = d.getDescricao() + " (R$ " + String.format(Locale.ROOT, "%.2f", d.getValor()).replace(".", ",") + ")";
                                break;
                            }
                        }
                    }
                    return new ItemImportadoPreviewDTO(
                            item.externalTxId(),
                            item.origem(),
                            item.descricao(),
                            item.valor(),
                            item.tipo(),
                            item.data(),
                            item.categoriaSugerida(),
                            jaImp,
                            item.transferenciaInterna(),
                            conciliarId,
                            conciliarDesc
                    );
                })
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
                throw new PluggyIntegrationException("Não foi possível autenticar na API do Open Finance no momento (status " + response.statusCode() + ").");
            }

            JsonNode json = objectMapper.readTree(response.body());
            String key = json.path("apiKey").asText("");
            if (key.isBlank()) {
                throw new PluggyIntegrationException("Resposta inválida ao autenticar no Open Finance.");
            }
            cachedApiKey = key;
            cachedApiKeyExpiresAt = agora.plusSeconds(TOKEN_CACHE_SEGUNDOS);
            return key;
        } catch (PluggyIntegrationException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro de comunicação ao autenticar na Pluggy: {}", e.getMessage());
            throw new PluggyIntegrationException("Erro ao conectar com o servidor do Open Finance.");
        }
    }

    protected JsonNode executarGetPluggyOpcional(String pathRelativo, String apiKey) {
        try {
            return executarGetPluggy(pathRelativo, apiKey);
        } catch (PluggyIntegrationException e) {
            log.debug("Endpoint opcional Open Finance indisponível em {}: {}", pathRelativo, e.getMessage());
            return null;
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
                log.warn("Pluggy API retornou status {} em {}: {}", response.statusCode(), pathRelativo, response.body());
                throw new PluggyIntegrationException("Provedor Open Finance recusou a consulta (status " + response.statusCode() + ").");
            }
            return objectMapper.readTree(response.body());
        } catch (PluggyIntegrationException e) {
            throw e;
        } catch (Exception e) {
            log.error("Erro ao consultar Pluggy API ({}): {}", pathRelativo, e.getMessage());
            throw new PluggyIntegrationException("Falha ao buscar dados no Open Finance.");
        }
    }

    private LocalDate parsearDataSegura(String raw, LocalDate fallback) {
        if (raw == null || raw.length() < 10) {
            return fallback;
        }
        try {
            return LocalDate.parse(raw.substring(0, 10));
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private String mapearCategoriaPluggy(String descricao, String catPluggy) {
        String base = ExtratoImportadorService.categorizarAutomaticamente(descricao + " " + (catPluggy != null ? catPluggy : ""));
        if (!"Outros".equals(base)) {
            return base;
        }
        String c = (catPluggy != null ? catPluggy : "").toLowerCase(Locale.ROOT);
        if (c.contains("food") || c.contains("eating") || c.contains("grocer") || c.contains("aliment")) return "Alimentação";
        if (c.contains("transport") || c.contains("auto") || c.contains("fuel")) return "Transporte";
        if (c.contains("health") || c.contains("pharm") || c.contains("saude") || c.contains("saúde")) return "Saúde";
        if (c.contains("hous") || c.contains("util") || c.contains("morad") || c.contains("home")) return "Moradia";
        if (c.contains("educ")) return "Educação";
        if (c.contains("entertain") || c.contains("leisure") || c.contains("lazer")) return "Lazer";
        if (c.contains("digital") || c.contains("subscr") || c.contains("telecom")) return "Assinaturas";
        return "Outros";
    }

    private String resolverInstituicaoReal(String connectorNome, List<String> pistasBanco) {
        if (connectorNome != null && !connectorNome.isBlank() && !connectorNome.equalsIgnoreCase("MeuPluggy") && !connectorNome.equalsIgnoreCase("Pluggy")) {
            String identificada = identificarBancoEmTexto(connectorNome);
            return identificada != null ? identificada : ExtratoImportadorService.sanitizarDescricao(connectorNome);
        }

        for (String pista : pistasBanco) {
            if (pista == null || pista.isBlank() || pista.equalsIgnoreCase("MeuPluggy")) {
                continue;
            }
            String identificada = identificarBancoEmTexto(pista);
            if (identificada != null) {
                return identificada;
            }
        }

        for (String pista : pistasBanco) {
            if (pista != null && !pista.isBlank() && !pista.equalsIgnoreCase("MeuPluggy")) {
                return ExtratoImportadorService.sanitizarDescricao(pista);
            }
        }
        return "Open Finance";
    }

    private String identificarBancoEmTexto(String texto) {
        String norm = texto.toUpperCase(Locale.ROOT)
                .replace("Ú", "U").replace("Á", "A").replace("Ã", "A")
                .replace("É", "E").replace("Ê", "E").replace("Í", "I").replace("Ó", "O");
        if (norm.contains("NU PAGAMENTOS") || norm.contains("NU FINANCEIRA") || norm.contains("NUBANK")
                || norm.contains("NU INVEST") || norm.contains("ROXINHO") || norm.contains("CAIXINHA")) {
            return "Nubank";
        }
        if (norm.contains("MERCADO PAGO") || norm.contains("MERCADOPAGO")) {
            return "Mercado Pago";
        }
        if (norm.contains("ITAU")) {
            return "Itaú";
        }
        if (norm.contains("BANCO INTER") || norm.contains("INTER S.A") || norm.contains("INTER PAG")) {
            return "Banco Inter";
        }
        if (norm.contains("BRADESCO")) return "Bradesco";
        if (norm.contains("SANTANDER")) return "Santander";
        if (norm.contains("BANCO DO BRASIL")) return "Banco do Brasil";
        if (norm.contains("CAIXA ECONOMICA")) return "Caixa";
        if (norm.contains("BTG")) return "BTG Pactual";
        if (norm.contains("XP INVEST")) return "XP Investimentos";
        if (norm.contains("C6 BANK") || norm.contains("BANCO C6")) return "C6 Bank";
        if (norm.contains("PICPAY")) return "PicPay";
        if (norm.contains("SICOOB")) return "Sicoob";
        if (norm.contains("SICREDI")) return "Sicredi";
        return null;
    }

    private String limparNomeConta(String nomeOriginal, String instituicaoReal, String tipo) {
        String nome = nomeOriginal == null ? "" : nomeOriginal.trim();
        if (nome.isBlank() || nome.equalsIgnoreCase(instituicaoReal)) {
            return "CREDIT".equalsIgnoreCase(tipo) ? "Cartão de Crédito" : "Conta Corrente";
        }
        if (nome.toLowerCase(Locale.ROOT).startsWith("nu pagamentos")) {
            return "Conta Nubank";
        }
        if (nome.equalsIgnoreCase("banco inter")) {
            return "Conta Corrente";
        }
        if (nome.equalsIgnoreCase("platinum") || nome.equalsIgnoreCase("gold") || nome.equalsIgnoreCase("black")) {
            return "Cartão " + Character.toUpperCase(nome.charAt(0)) + nome.substring(1).toLowerCase(Locale.ROOT);
        }
        return nome;
    }

    private boolean verificarContaPertenceAosItens(String accountId, String apiKey) {
        for (String itemId : listarItemIdsConfigurados()) {
            JsonNode accRoot = executarGetPluggyOpcional("/accounts?itemId=" + itemId, apiKey);
            JsonNode accResults = accRoot != null ? accRoot.path("results") : null;
            if (accResults != null && accResults.isArray()) {
                for (JsonNode acc : accResults) {
                    if (accountId.equalsIgnoreCase(acc.path("id").asText(""))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public void processarWebhook(String rawBody, String headerSecret, String pluggySignature) {
        if (!isModuloConfigurado()) {
            throw new AccessDeniedException("Integração Open Finance não configurada no servidor.");
        }
        boolean temSegredoCustom = pluggyWebhookSecret != null && !pluggyWebhookSecret.isBlank();
        boolean temSigningSecret = pluggyWebhookSigningSecret != null && !pluggyWebhookSigningSecret.isBlank();
        if (!temSegredoCustom && !temSigningSecret) {
            throw new AccessDeniedException("Segredo de webhook não configurado no servidor.");
        }

        if (temSegredoCustom) {
            byte[] esperado = pluggyWebhookSecret.trim().getBytes(StandardCharsets.UTF_8);
            byte[] recebido = headerSecret != null ? headerSecret.trim().getBytes(StandardCharsets.UTF_8) : new byte[0];
            if (!MessageDigest.isEqual(esperado, recebido)) {
                throw new BadCredentialsException("Segredo de webhook inválido.");
            }
        }
        if (temSigningSecret && !validarAssinaturaPluggy(rawBody, pluggySignature)) {
            throw new BadCredentialsException("Assinatura X-Pluggy-Signature inválida.");
        }

        if (rawBody == null || rawBody.isBlank()) {
            return;
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception e) {
            throw new IllegalArgumentException("Payload de webhook JSON inválido.");
        }

        String clientIdPayload = root.path("clientId").asText("").trim();
        if (!clientIdPayload.isBlank() && !clientIdPayload.equals(pluggyClientId.trim())) {
            throw new AccessDeniedException("Webhook rejeitado: clientId divergente.");
        }

        String evento = ExtratoImportadorService.sanitizarDescricao(root.path("event").asText("desconhecido"));
        String eventId = root.path("eventId").asText("").trim();
        String itemId = root.path("itemId").asText("").trim();
        if (itemId.isBlank() && evento.startsWith("item/")) {
            itemId = root.path("id").asText("").trim();
        }

        if (!itemId.isBlank() && !listarItemIdsConfigurados().contains(itemId)) {
            log.debug("Webhook ignorado para itemId não configurado: {}", itemId);
            return;
        }

        String chaveDedup = !eventId.isBlank() ? eventId : (evento + "|" + itemId + "|" + Instant.now().getEpochSecond());
        String instituicao = !itemId.isBlank()
                ? cacheInstituicaoPorItem.getOrDefault(itemId, "Conexão Open Finance")
                : "Open Finance";
        String recebidoEm = HORA_BR_FMT.format(Instant.now());

        synchronized (ultimosWebhooks) {
            if (!eventId.isBlank() && eventosWebhookProcessados.contains(eventId)) {
                return;
            }
            if (!eventId.isBlank()) {
                eventosWebhookProcessados.add(eventId);
                if (eventosWebhookProcessados.size() > 500) {
                    Iterator<String> it = eventosWebhookProcessados.iterator();
                    if (it.hasNext()) {
                        it.next();
                        it.remove();
                    }
                }
            }
            ultimosWebhooks.addFirst(new PluggyWebhookEventoDTO(chaveDedup, evento, itemId, instituicao, recebidoEm));
            while (ultimosWebhooks.size() > MAX_WEBHOOK_HISTORICO) {
                ultimosWebhooks.removeLast();
            }
        }
        cacheVisaoPorUsuario.clear();
        if (mensageriaService != null) {
            mensageriaService.notificarEventoPluggy(instituicao, evento);
        }
    }

    public List<PluggyWebhookEventoDTO> listarUltimosWebhooks() {
        synchronized (ultimosWebhooks) {
            return List.copyOf(ultimosWebhooks);
        }
    }

    private boolean validarAssinaturaPluggy(String rawBody, String signatureHeader) {
        if (signatureHeader == null || signatureHeader.isBlank() || rawBody == null) {
            return false;
        }
        String timestamp = null;
        String v1 = null;
        for (String parte : signatureHeader.split(",")) {
            String[] kv = parte.trim().split("=", 2);
            if (kv.length == 2) {
                if ("t".equals(kv[0])) timestamp = kv[1].trim();
                else if ("v1".equals(kv[0])) v1 = kv[1].trim().toLowerCase(Locale.ROOT);
            }
        }
        if (v1 == null) {
            return false;
        }
        String payloadAssinado = rawBody;
        if (timestamp != null) {
            try {
                long ts = Long.parseLong(timestamp);
                if (Math.abs(Instant.now().getEpochSecond() - ts) > WEBHOOK_TOLERANCIA_SEGUNDOS) {
                    return false;
                }
                payloadAssinado = timestamp + "." + rawBody;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pluggyWebhookSigningSecret.trim().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hmac = mac.doFinal(payloadAssinado.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hmac.length * 2);
            for (byte b : hmac) {
                hex.append(String.format("%02x", b));
            }
            return MessageDigest.isEqual(
                    hex.toString().getBytes(StandardCharsets.UTF_8),
                    v1.getBytes(StandardCharsets.UTF_8)
            );
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isModuloConfigurado() {
        return pluggyClientId != null && !pluggyClientId.isBlank()
                && pluggyClientSecret != null && !pluggyClientSecret.isBlank()
                && pluggyAllowedEmail != null && !pluggyAllowedEmail.isBlank();
    }

    private boolean isUsuarioAutorizado(Usuario usuario) {
        if (!isModuloConfigurado()) {
            return false;
        }
        return AuthService.isDonoOpenFinance(usuario, pluggyAllowedEmail);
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

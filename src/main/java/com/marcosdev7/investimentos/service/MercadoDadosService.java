package com.marcosdev7.investimentos.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.marcosdev7.investimentos.dto.AtivoMercadoDTO;
import com.marcosdev7.investimentos.dto.IndicadoresMercadoDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

@Slf4j
@Service
public class MercadoDadosService {

    private static final Pattern TICKER_PATTERN = Pattern.compile("^[A-Z]{4}[0-9]{1,2}$");
    private static final BigDecimal BARSI_DY_MINIMO = new BigDecimal("0.06");
    private static final BigDecimal CEM = new BigDecimal("100");
    private static final long CACHE_TTL_SEGUNDOS = 1_800L; // 30 minutos
    private static final Set<String> ETFS_CONHECIDOS = Set.of(
            "BOVA11", "BOVV11", "BBOV11", "IVVB11", "SMAL11", "HASH11", "DIVO11",
            "XINA11", "SPXI11", "NASD11", "WRLD11", "MATB11", "FIND11", "NDIV11",
            "GOLD11", "IMAB11", "IRFM11", "B5P211", "QBTC11", "BITH11", "TECK11",
            "XFIX11", "IFIX11"
    );
    private static final Set<String> UNITS_ACOES_CONHECIDAS = Set.of(
            "TAEE11", "SANB11", "BPAC11", "SAPR11", "KLBN11", "ALUP11",
            "ENGI11", "TRPL11", "SULA11", "IGTI11", "BRBI11", "VITT11"
    );
    private static final Map<String, String> SETORES_BESST = Map.ofEntries(
            Map.entry("BBAS3", "BESST • Bancos"),
            Map.entry("ITUB4", "BESST • Bancos"),
            Map.entry("ITUB3", "BESST • Bancos"),
            Map.entry("SANB11", "BESST • Bancos"),
            Map.entry("BBDC4", "BESST • Bancos"),
            Map.entry("BPAC11", "BESST • Bancos"),
            Map.entry("ABCB4", "BESST • Bancos"),
            Map.entry("BRSR6", "BESST • Bancos"),
            Map.entry("TAEE11", "BESST • Energia"),
            Map.entry("TRPL4", "BESST • Energia"),
            Map.entry("ISAE4", "BESST • Energia"),
            Map.entry("EGIE3", "BESST • Energia"),
            Map.entry("CPLE6", "BESST • Energia"),
            Map.entry("CMIG4", "BESST • Energia"),
            Map.entry("ELET3", "BESST • Energia"),
            Map.entry("EQTL3", "BESST • Energia"),
            Map.entry("SAPR11", "BESST • Saneamento"),
            Map.entry("SAPR4", "BESST • Saneamento"),
            Map.entry("CSMG3", "BESST • Saneamento"),
            Map.entry("SBSP3", "BESST • Saneamento"),
            Map.entry("BBSE3", "BESST • Seguros"),
            Map.entry("CXSE3", "BESST • Seguros"),
            Map.entry("PSSA3", "BESST • Seguros"),
            Map.entry("IRBR3", "BESST • Seguros"),
            Map.entry("VIVT3", "BESST • Telecom"),
            Map.entry("TIMS3", "BESST • Telecom")
    );
    private static final DateTimeFormatter HORA_FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm")
            .withZone(ZoneId.of("America/Sao_Paulo"));
    private static final ExecutorService MERCADO_EXECUTOR = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "ff-mercado-http");
        t.setDaemon(true);
        return t;
    });

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private volatile CacheEntry<IndicadoresMercadoDTO> cacheIndicadores;
    private volatile CacheEntry<List<AtivoMercadoDTO>> cacheTesouro;
    private final Map<String, CacheEntry<AtivoMercadoDTO>> cacheAtivosB3 = new ConcurrentHashMap<>();

    public IndicadoresMercadoDTO obterIndicadoresBcb() {
        CacheEntry<IndicadoresMercadoDTO> entry = cacheIndicadores;
        if (entry != null && !entry.expirado()) {
            return entry.valor();
        }

        CompletableFuture<BigDecimal> selicFuture = CompletableFuture.supplyAsync(() -> consultarUltimaSerieBcb(432), MERCADO_EXECUTOR);
        CompletableFuture<BigDecimal> cdiFuture = CompletableFuture.supplyAsync(() -> consultarUltimaSerieBcb(4389), MERCADO_EXECUTOR);
        CompletableFuture<BigDecimal> ipcaFuture = CompletableFuture.supplyAsync(() -> consultarUltimaSerieBcb(433), MERCADO_EXECUTOR);

        BigDecimal selic = selicFuture.join();
        BigDecimal cdi = cdiFuture.join();
        BigDecimal ipca = ipcaFuture.join();
        IndicadoresMercadoDTO dto = new IndicadoresMercadoDTO(
                selic,
                cdi,
                ipca,
                HORA_FMT.format(Instant.now())
        );
        if (selic != null || cdi != null || ipca != null) {
            cacheIndicadores = new CacheEntry<>(dto, Instant.now().plusSeconds(CACHE_TTL_SEGUNDOS));
        }
        return dto;
    }

    public List<AtivoMercadoDTO> obterRadarMercado(List<String> tickers) {
        List<String> limpos = sanitizarTickers(tickers);
        List<CompletableFuture<AtivoMercadoDTO>> ativosFutures = limpos.stream()
                .map(t -> CompletableFuture.supplyAsync(() -> consultarAtivoB3(t), MERCADO_EXECUTOR))
                .toList();
        CompletableFuture<List<AtivoMercadoDTO>> tesouroFuture =
                CompletableFuture.supplyAsync(this::obterDestaquesTesouroDireto, MERCADO_EXECUTOR);

        List<AtivoMercadoDTO> lista = new ArrayList<>();
        for (CompletableFuture<AtivoMercadoDTO> future : ativosFutures) {
            AtivoMercadoDTO ativo = future.join();
            if (ativo != null) {
                lista.add(ativo);
            }
        }
        lista.addAll(tesouroFuture.join());
        return lista;
    }

    public AtivoMercadoDTO consultarAtivoB3(String tickerLimpo) {
        if (tickerLimpo == null || !TICKER_PATTERN.matcher(tickerLimpo).matches()) {
            return null;
        }
        CacheEntry<AtivoMercadoDTO> cached = cacheAtivosB3.get(tickerLimpo);
        if (cached != null && !cached.expirado()) {
            return cached.valor();
        }

        String url = "https://query1.finance.yahoo.com/v8/finance/chart/" + tickerLimpo + ".SA?range=1y&interval=1wk&events=div";
        String body = executarGetTexto(url);
        if (body == null) {
            return null;
        }

        try {
            JsonNode result = objectMapper.readTree(body).path("chart").path("result");
            if (!result.isArray() || result.isEmpty()) {
                return null;
            }
            JsonNode root = result.get(0);
            JsonNode meta = root.path("meta");
            BigDecimal preco = meta.hasNonNull("regularMarketPrice")
                    ? meta.get("regularMarketPrice").decimalValue().setScale(2, RoundingMode.HALF_UP)
                    : null;
            if (preco == null || preco.compareTo(BigDecimal.ZERO) <= 0) {
                return null;
            }

            BigDecimal high52 = meta.hasNonNull("fiftyTwoWeekHigh") ? meta.get("fiftyTwoWeekHigh").decimalValue() : null;
            if (high52 == null || high52.compareTo(BigDecimal.ZERO) <= 0) {
                high52 = extrairMaximoFechamento(root.path("indicators").path("quote"));
            }

            BigDecimal variacao52Pct = BigDecimal.ZERO;
            if (high52 != null && high52.compareTo(BigDecimal.ZERO) > 0) {
                variacao52Pct = preco.subtract(high52)
                        .multiply(new BigDecimal("100"))
                        .divide(high52, 1, RoundingMode.HALF_UP);
            }

            BigDecimal div12m = somarDividendos12m(root.path("events").path("dividends"));
            BigDecimal dy = div12m.compareTo(BigDecimal.ZERO) > 0
                    ? div12m.multiply(CEM).divide(preco, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            BigDecimal precoTetoBarsi = div12m.compareTo(BigDecimal.ZERO) > 0
                    ? div12m.divide(BARSI_DY_MINIMO, 2, RoundingMode.HALF_UP)
                    : null;
            BigDecimal margemBarsiPct = (precoTetoBarsi != null && precoTetoBarsi.compareTo(BigDecimal.ZERO) > 0)
                    ? precoTetoBarsi.subtract(preco).multiply(CEM).divide(precoTetoBarsi, 1, RoundingMode.HALF_UP)
                    : null;

            String classe = classificarTickerB3(tickerLimpo);
            String setorBarsi = resolverSetorBarsi(tickerLimpo, classe);
            boolean ehEtf = ETFS_CONHECIDOS.contains(tickerLimpo);
            boolean abaixoTetoBarsi = margemBarsiPct != null && margemBarsiPct.compareTo(BigDecimal.ZERO) >= 0;
            boolean descontoBuffett = variacao52Pct.compareTo(new BigDecimal("-8.0")) <= 0;

            String recomendacaoCompra;
            String sinal;
            if ((abaixoTetoBarsi && descontoBuffett)
                    || (ehEtf && variacao52Pct.compareTo(new BigDecimal("-10.0")) <= 0)) {
                recomendacaoCompra = "COMPRA FORTE";
                sinal = abaixoTetoBarsi ? "Abaixo do Teto + Desconto" : "Desconto vs máxima 52s";
            } else if (abaixoTetoBarsi
                    || variacao52Pct.compareTo(new BigDecimal("-10.0")) <= 0
                    || (ehEtf && variacao52Pct.compareTo(new BigDecimal("-6.0")) <= 0)) {
                recomendacaoCompra = "BOM PARA COMPRAR";
                sinal = abaixoTetoBarsi ? "Abaixo do Preço Teto" : "Desconto vs máxima 52s";
            } else if (variacao52Pct.compareTo(new BigDecimal("-2.0")) >= 0
                    && (margemBarsiPct == null || margemBarsiPct.compareTo(new BigDecimal("-10.0")) < 0)) {
                recomendacaoCompra = "AGUARDAR";
                sinal = "Perto da máxima 52s";
            } else {
                recomendacaoCompra = "NEUTRO";
                sinal = "Preço em linha";
            }

            StringBuilder obsSb = new StringBuilder(setorBarsi);
            if (dy.compareTo(BigDecimal.ZERO) > 0) {
                obsSb.append(" • DY 12m ").append(dy).append("%");
            }
            if (precoTetoBarsi != null) {
                obsSb.append(" • Teto Barsi R$ ").append(precoTetoBarsi);
            }
            AtivoMercadoDTO dto = new AtivoMercadoDTO(
                    tickerLimpo,
                    classe,
                    preco,
                    variacao52SemPctSeguro(variacao52Pct),
                    dy,
                    precoTetoBarsi,
                    margemBarsiPct,
                    setorBarsi,
                    recomendacaoCompra,
                    sinal,
                    obsSb.toString()
            );
            cacheAtivosB3.put(tickerLimpo, new CacheEntry<>(dto, Instant.now().plusSeconds(CACHE_TTL_SEGUNDOS)));
            return dto;
        } catch (Exception e) {
            log.debug("Falha ao interpretar cotação Yahoo para {}: {}", tickerLimpo, e.getMessage());
            return null;
        }
    }

    public List<AtivoMercadoDTO> obterDestaquesTesouroDireto() {
        CacheEntry<List<AtivoMercadoDTO>> cached = cacheTesouro;
        if (cached != null && !cached.expirado()) {
            return cached.valor();
        }
        String url = "https://www.tesourodireto.com.br/json/br/com/b3/tesourodireto/service/api/treasurybondsinfo.json";
        String body = executarGetTexto(url);
        if (body == null) {
            return List.of();
        }
        try {
            JsonNode lista = objectMapper.readTree(body).path("response").path("TrsrBdTradgList");
            if (!lista.isArray()) {
                return List.of();
            }
            List<AtivoMercadoDTO> destaques = new ArrayList<>();
            for (JsonNode item : lista) {
                JsonNode bond = item.path("TrsrBd");
                String nome = bond.path("nm").asText("").trim();
                BigDecimal preco = bond.hasNonNull("untrInvstmtVal") ? bond.get("untrInvstmtVal").decimalValue() : BigDecimal.ZERO;
                BigDecimal taxa = bond.hasNonNull("anulInvstmtRate") ? bond.get("anulInvstmtRate").decimalValue() : BigDecimal.ZERO;
                if (nome.isBlank() || taxa.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                if (nome.contains("Selic") || nome.contains("IPCA+") || nome.contains("Prefixado")) {
                    if (destaques.size() >= 4) {
                        continue;
                    }
                    BigDecimal taxaScaled = taxa.setScale(2, RoundingMode.HALF_UP);
                    String sinal = taxa.compareTo(new BigDecimal("6.0")) >= 0 ? "Taxa atrativa" : "Taxa de mercado";
                    String rec = taxa.compareTo(new BigDecimal("6.5")) >= 0
                            ? "COMPRA FORTE"
                            : (taxa.compareTo(new BigDecimal("6.0")) >= 0 ? "BOM PARA COMPRAR" : "NEUTRO");
                    destaques.add(new AtivoMercadoDTO(
                            nome,
                            "Tesouro Direto",
                            preco.setScale(2, RoundingMode.HALF_UP),
                            BigDecimal.ZERO,
                            taxaScaled,
                            null,
                            null,
                            "Renda Fixa Soberana",
                            rec,
                            sinal,
                            "Taxa atual: " + taxaScaled + "% a.a."
                    ));
                }
            }
            if (!destaques.isEmpty()) {
                cacheTesouro = new CacheEntry<>(destaques, Instant.now().plusSeconds(CACHE_TTL_SEGUNDOS * 6));
            }
            return destaques;
        } catch (Exception e) {
            log.debug("Não foi possível ler taxas do Tesouro Direto: {}", e.getMessage());
            return List.of();
        }
    }

    public static List<String> sanitizarTickers(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        return raw.stream()
                .filter(Objects::nonNull)
                .map(t -> t.trim().toUpperCase(Locale.ROOT).replace(".SA", ""))
                .filter(t -> TICKER_PATTERN.matcher(t).matches())
                .distinct()
                .limit(12)
                .toList();
    }

    public static boolean ehTickerFii(String ticker) {
        if (ticker == null) {
            return false;
        }
        String norm = ticker.trim().toUpperCase(Locale.ROOT).replace(".SA", "");
        if (ETFS_CONHECIDOS.contains(norm) || UNITS_ACOES_CONHECIDAS.contains(norm) || SETORES_BESST.containsKey(norm)) {
            return false;
        }
        return norm.matches("^[A-Z]{4}11B?$");
    }

    public static String classificarTickerB3(String ticker) {
        String norm = ticker != null ? ticker.trim().toUpperCase(Locale.ROOT).replace(".SA", "") : "";
        if (ETFS_CONHECIDOS.contains(norm) || UNITS_ACOES_CONHECIDAS.contains(norm) || SETORES_BESST.containsKey(norm)) {
            return "Ações / ETFs";
        }
        if (ehTickerFii(norm)) {
            return "FIIs";
        }
        return "Ações / ETFs";
    }

    public static String resolverSetorBarsi(String ticker, String classe) {
        if (ticker != null && SETORES_BESST.containsKey(ticker)) {
            return SETORES_BESST.get(ticker);
        }
        if (ticker != null && ETFS_CONHECIDOS.contains(ticker)) {
            return "ARCA • ETF Global";
        }
        if ("FIIs".equals(classe)) {
            return "Real Estate • FII";
        }
        if ("Tesouro Direto".equals(classe)) {
            return "Renda Fixa Soberana";
        }
        return "Ação B3";
    }

    private BigDecimal variacao52SemPctSeguro(BigDecimal variacao52Pct) {
        return variacao52Pct != null ? variacao52Pct : BigDecimal.ZERO;
    }

    protected String executarGetTexto(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("accept", "application/json")
                    .header("user-agent", "FinancialFamily/1.0")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body();
            }
            return null;
        } catch (Exception e) {
            log.debug("Falha ao consultar API pública {}: {}", url, e.getMessage());
            return null;
        }
    }

    private BigDecimal consultarUltimaSerieBcb(int codigoSerie) {
        String url = "https://api.bcb.gov.br/dados/serie/bcdata.sgs." + codigoSerie + "/dados/ultimos/1?formato=json";
        String body = executarGetTexto(url);
        if (body == null) {
            return null;
        }
        try {
            JsonNode arr = objectMapper.readTree(body);
            if (arr.isArray() && !arr.isEmpty()) {
                String valStr = arr.get(0).path("valor").asText("").replace(",", ".").trim();
                if (!valStr.isBlank()) {
                    return new BigDecimal(valStr).setScale(2, RoundingMode.HALF_UP);
                }
            }
        } catch (Exception e) {
            log.debug("Erro ao interpretar série BCB {}: {}", codigoSerie, e.getMessage());
        }
        return null;
    }

    private BigDecimal extrairMaximoFechamento(JsonNode quoteArray) {
        if (!quoteArray.isArray() || quoteArray.isEmpty()) return null;
        JsonNode closes = quoteArray.get(0).path("close");
        if (!closes.isArray()) return null;
        BigDecimal max = null;
        for (JsonNode c : closes) {
            if (c.isNumber()) {
                BigDecimal v = c.decimalValue();
                if (max == null || v.compareTo(max) > 0) {
                    max = v;
                }
            }
        }
        return max;
    }

    private BigDecimal somarDividendos12m(JsonNode divs) {
        if (!divs.isObject()) return BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        Iterator<JsonNode> it = divs.elements();
        while (it.hasNext()) {
            JsonNode d = it.next();
            if (d.hasNonNull("amount")) {
                total = total.add(d.get("amount").decimalValue());
            }
        }
        return total;
    }

    private record CacheEntry<T>(T valor, Instant expiraEm) {
        boolean expirado() {
            return Instant.now().isAfter(expiraEm);
        }
    }
}

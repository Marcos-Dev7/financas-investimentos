package com.marcosdev7.planejador.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.planejador.domain.TransacaoImportada;
import com.marcosdev7.planejador.dto.*;
import com.marcosdev7.planejador.repository.TransacaoImportadaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class ExtratoImportadorService {

    public static final int MAX_FILE_BYTES = 1_048_576; // 1 MB
    public static final int MAX_ITENS_POR_ARQUIVO = 500;

    private static final Pattern OFX_BLOCO_PATTERN = Pattern.compile("(?is)<STMTTRN>(.*?)</STMTTRN>");
    private static final Pattern OFX_TAG_VALOR_PATTERN = Pattern.compile("(?im)<([A-Z0-9_]+)>([^<\\r\\n]+)");

    private static final Map<String, String> REGRAS_CATEGORIA = new LinkedHashMap<>();

    static {
        REGRAS_CATEGORIA.put("UBER", "Transporte");
        REGRAS_CATEGORIA.put("99APP", "Transporte");
        REGRAS_CATEGORIA.put("99POP", "Transporte");
        REGRAS_CATEGORIA.put("POSTO", "Transporte");
        REGRAS_CATEGORIA.put("COMBUSTIVEL", "Transporte");
        REGRAS_CATEGORIA.put("ESTACIONAMENTO", "Transporte");
        REGRAS_CATEGORIA.put("IFOOD", "Alimentação");
        REGRAS_CATEGORIA.put("SUPERMERCADO", "Alimentação");
        REGRAS_CATEGORIA.put("MERCADO", "Alimentação");
        REGRAS_CATEGORIA.put("PADARIA", "Alimentação");
        REGRAS_CATEGORIA.put("RESTAURANTE", "Alimentação");
        REGRAS_CATEGORIA.put("ACOUGUE", "Alimentação");
        REGRAS_CATEGORIA.put("ALUGUEL", "Moradia");
        REGRAS_CATEGORIA.put("CONDOMINIO", "Moradia");
        REGRAS_CATEGORIA.put("ENERGIA", "Moradia");
        REGRAS_CATEGORIA.put("CEMIG", "Moradia");
        REGRAS_CATEGORIA.put("ENEL", "Moradia");
        REGRAS_CATEGORIA.put("COPASA", "Moradia");
        REGRAS_CATEGORIA.put("SABESP", "Moradia");
        REGRAS_CATEGORIA.put("INTERNET", "Assinaturas");
        REGRAS_CATEGORIA.put("NETFLIX", "Assinaturas");
        REGRAS_CATEGORIA.put("SPOTIFY", "Assinaturas");
        REGRAS_CATEGORIA.put("AMAZON PRIME", "Assinaturas");
        REGRAS_CATEGORIA.put("YOUTUBE", "Assinaturas");
        REGRAS_CATEGORIA.put("FARMACIA", "Saúde");
        REGRAS_CATEGORIA.put("DROGARIA", "Saúde");
        REGRAS_CATEGORIA.put("UNIMED", "Saúde");
        REGRAS_CATEGORIA.put("HOSPITAL", "Saúde");
        REGRAS_CATEGORIA.put("FACULDADE", "Educação");
        REGRAS_CATEGORIA.put("ESCOLA", "Educação");
        REGRAS_CATEGORIA.put("UDEMY", "Educação");
        REGRAS_CATEGORIA.put("CINEMA", "Lazer");
        REGRAS_CATEGORIA.put("INGRESSO", "Lazer");
    }

    private final TransacaoImportadaRepository transacaoImportadaRepository;
    private final DespesaRepository despesaRepository;
    private final SaldoRepository saldoRepository;

    public List<ItemImportadoPreviewDTO> gerarPreviewArquivo(MultipartFile file) {
        Usuario usuario = exigirUsuarioAutenticado();
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Selecione um arquivo CSV ou OFX não vazio.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Arquivo muito grande. O limite máximo é de 1 MB.");
        }

        String nome = (file.getOriginalFilename() != null ? file.getOriginalFilename() : "").toLowerCase(Locale.ROOT);
        String conteudo;
        try {
            conteudo = new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Não foi possível ler o conteúdo do arquivo enviado.");
        }

        if (conteudo.contains("\u0000")) {
            throw new IllegalArgumentException("Formato de arquivo inválido (conteúdo binário não suportado).");
        }

        boolean isOfx = nome.endsWith(".ofx") || conteudo.toUpperCase(Locale.ROOT).contains("<OFX>") || conteudo.toUpperCase(Locale.ROOT).contains("OFXHEADER:");
        if (!isOfx && !nome.endsWith(".csv") && !conteudo.contains(",") && !conteudo.contains(";")) {
            throw new IllegalArgumentException("Envie um arquivo válido nos formatos .csv ou .ofx.");
        }

        List<ItemImportadoPreviewDTO> extraidos = isOfx
                ? parsearOfx(conteudo)
                : parsearCsv(conteudo);

        if (extraidos.isEmpty()) {
            throw new IllegalArgumentException("Nenhuma transação válida foi encontrada no arquivo.");
        }

        String origem = isOfx ? "OFX" : "CSV";
        List<String> ids = extraidos.stream().map(ItemImportadoPreviewDTO::externalTxId).toList();
        Set<String> jaImportados = transacaoImportadaRepository.findExistingExternalIds(usuario.getId(), origem, ids);

        return extraidos.stream()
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

    @Transactional
    public ResultadoImportacaoDTO confirmarImportacao(ConfirmarImportacaoRequestDTO request) {
        Usuario usuario = exigirUsuarioAutenticado();
        return gravarItensImportados(usuario, request.origem(), request.itens());
    }

    @Transactional
    public ResultadoImportacaoDTO gravarItensImportados(Usuario usuario, String origem, List<ConfirmarImportacaoItemDTO> itens) {
        List<String> todosIds = itens.stream().map(ConfirmarImportacaoItemDTO::externalTxId).toList();
        Set<String> existentes = new HashSet<>(
                transacaoImportadaRepository.findExistingExternalIds(usuario.getId(), origem, todosIds)
        );

        int importados = 0;
        int duplicados = 0;

        for (ConfirmarImportacaoItemDTO item : itens) {
            String extId = sanitizarIdExterno(item.externalTxId());
            if (!existentes.add(extId)) {
                duplicados++;
                continue;
            }

            String descLimpa = sanitizarDescricao(item.descricao());
            String catLimpa = sanitizarCategoria(item.categoria(), descLimpa);
            Mes mes = Mes.values()[item.data().getMonthValue() - 1];
            int ano = item.data().getYear();

            Long despesaId = null;
            Long saldoId = null;

            if ("RECEITA".equals(item.tipo())) {
                Saldo saldo = new Saldo(descLimpa, item.valor(), mes, ano);
                saldo.setUsuario(usuario);
                saldoId = saldoRepository.save(saldo).getId();
            } else {
                Despesa despesa = new Despesa(
                        descLimpa,
                        mes,
                        ano,
                        item.valor(),
                        Boolean.TRUE.equals(item.isFixa()),
                        item.data(),
                        catLimpa
                );
                despesa.setUsuario(usuario);
                despesaId = despesaRepository.save(despesa).getId();
            }

            transacaoImportadaRepository.save(new TransacaoImportada(
                    usuario,
                    origem,
                    extId,
                    descLimpa,
                    item.valor(),
                    item.tipo(),
                    item.data(),
                    catLimpa,
                    despesaId,
                    saldoId
            ));
            importados++;
        }

        String msg = importados > 0
                ? String.format("%d lançamento(s) importado(s)%s.", importados, duplicados > 0 ? " (" + duplicados + " duplicado(s) ignorado(s))" : "")
                : "Todos os itens selecionados já haviam sido importados anteriormente.";

        return new ResultadoImportacaoDTO(importados, duplicados, msg);
    }

    protected List<ItemImportadoPreviewDTO> parsearOfx(String conteudo) {
        String upper = conteudo.toUpperCase(Locale.ROOT);
        if (upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY")) {
            throw new IllegalArgumentException("Arquivo OFX rejeitado por conter declarações XML não permitidas.");
        }

        Matcher matcher = OFX_BLOCO_PATTERN.matcher(conteudo);
        List<ItemImportadoPreviewDTO> resultado = new ArrayList<>();
        int indice = 0;

        while (matcher.find() && resultado.size() < MAX_ITENS_POR_ARQUIVO) {
            indice++;
            String bloco = matcher.group(1);
            Map<String, String> campos = new HashMap<>();
            Matcher tagMatcher = OFX_TAG_VALOR_PATTERN.matcher(bloco);
            while (tagMatcher.find()) {
                campos.put(tagMatcher.group(1).toUpperCase(Locale.ROOT), tagMatcher.group(2).trim());
            }

            BigDecimal valorBruto = parsearNumeroFlexivel(campos.get("TRNAMT"));
            LocalDate data = parsearDataOfx(campos.get("DTPOSTED"));
            String memo = campos.getOrDefault("MEMO", campos.getOrDefault("NAME", "Transação OFX"));
            String descricao = sanitizarDescricao(memo);
            if (valorBruto == null || valorBruto.compareTo(BigDecimal.ZERO) == 0 || data == null) {
                continue;
            }

            String trnType = campos.getOrDefault("TRNTYPE", "").toUpperCase(Locale.ROOT);
            boolean isReceita = valorBruto.compareTo(BigDecimal.ZERO) > 0 && !"DEBIT".equals(trnType);
            BigDecimal valorAbs = valorBruto.abs();

            String fitid = sanitizarIdExterno(campos.get("FITID"));
            if (fitid.isBlank()) {
                fitid = gerarHashDeterministic(data + "|" + valorBruto.toPlainString() + "|" + descricao + "|" + indice);
            }

            resultado.add(new ItemImportadoPreviewDTO(
                    fitid,
                    "OFX",
                    descricao,
                    valorAbs,
                    isReceita ? "RECEITA" : "DESPESA",
                    data,
                    categorizarAutomaticamente(descricao),
                    false
            ));
        }

        return resultado;
    }

    protected List<ItemImportadoPreviewDTO> parsearCsv(String conteudo) {
        String[] linhas = conteudo.replace("\r\n", "\n").replace("\r", "\n").split("\n");
        List<ItemImportadoPreviewDTO> resultado = new ArrayList<>();

        char separador = ';';
        for (String linha : linhas) {
            if (!linha.isBlank()) {
                int qtdPontoVirgula = contarChar(linha, ';');
                int qtdVirgula = contarChar(linha, ',');
                separador = qtdPontoVirgula >= qtdVirgula ? ';' : ',';
                break;
            }
        }

        int idxData = 0;
        int idxDesc = 1;
        int idxValor = 2;
        boolean cabecalhoDetectado = false;
        Map<String, Integer> ocorrenciasHash = new HashMap<>();

        for (String linhaBruta : linhas) {
            if (resultado.size() >= MAX_ITENS_POR_ARQUIVO) {
                break;
            }
            if (linhaBruta == null || linhaBruta.isBlank()) {
                continue;
            }

            List<String> colunas = dividirLinhaCsv(linhaBruta, separador);
            if (colunas.size() < 3) {
                continue;
            }

            if (!cabecalhoDetectado && pareceCabecalho(colunas)) {
                cabecalhoDetectado = true;
                for (int i = 0; i < colunas.size(); i++) {
                    String h = colunas.get(i).trim().toLowerCase(Locale.ROOT);
                    if (h.contains("data") || h.contains("date")) idxData = i;
                    else if (h.contains("desc") || h.contains("title") || h.contains("memo") || h.contains("hist") || h.contains("estab")) idxDesc = i;
                    else if (h.contains("valor") || h.contains("amount") || h.contains("quantia")) idxValor = i;
                }
                continue;
            }
            cabecalhoDetectado = true;

            int maxIdx = Math.max(idxData, Math.max(idxDesc, idxValor));
            if (colunas.size() <= maxIdx) {
                continue;
            }

            LocalDate data = parsearDataCsv(colunas.get(idxData));
            BigDecimal valorBruto = parsearNumeroFlexivel(colunas.get(idxValor));
            String descricao = sanitizarDescricao(colunas.get(idxDesc));
            if (data == null || valorBruto == null || valorBruto.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }

            boolean isReceita = valorBruto.compareTo(BigDecimal.ZERO) > 0 && !colunas.get(idxValor).trim().startsWith("-");
            // Em faturas de cartão Nubank/Bancos, compras frequentemente vêm positivas no CSV quando há cabeçalho 'title'/'amount'
            String rawLinhaLower = linhaBruta.toLowerCase(Locale.ROOT);
            if (isReceita && rawLinhaLower.contains("compra")) {
                isReceita = false;
            }

            BigDecimal valorAbs = valorBruto.abs();
            String chaveBase = data + "|" + valorBruto.toPlainString() + "|" + descricao.toLowerCase(Locale.ROOT);
            int seq = ocorrenciasHash.merge(chaveBase, 1, Integer::sum);
            String extId = gerarHashDeterministic(chaveBase + "#" + seq);

            resultado.add(new ItemImportadoPreviewDTO(
                    extId,
                    "CSV",
                    descricao,
                    valorAbs,
                    isReceita ? "RECEITA" : "DESPESA",
                    data,
                    categorizarAutomaticamente(descricao),
                    false
            ));
        }

        return resultado;
    }

    public static String categorizarAutomaticamente(String descricao) {
        if (descricao == null || descricao.isBlank()) {
            return "Outros";
        }
        String normalizado = descricao.toUpperCase(Locale.ROOT)
                .replace("Á", "A").replace("À", "A").replace("Ã", "A").replace("Â", "A")
                .replace("É", "E").replace("Ê", "E")
                .replace("Í", "I")
                .replace("Ó", "O").replace("Ô", "O").replace("Õ", "O")
                .replace("Ú", "U").replace("Ç", "C");

        for (Map.Entry<String, String> entry : REGRAS_CATEGORIA.entrySet()) {
            if (normalizado.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return "Outros";
    }

    public static String sanitizarDescricao(String texto) {
        if (texto == null) {
            return "Lançamento";
        }
        String limpo = texto.replaceAll("[\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
        while (!limpo.isEmpty() && ("=+-@".indexOf(limpo.charAt(0)) >= 0)) {
            limpo = limpo.substring(1).trim();
        }
        if (limpo.length() > 100) {
            limpo = limpo.substring(0, 100).trim();
        }
        return limpo.length() < 2 ? "Lançamento" : limpo;
    }

    private String sanitizarCategoria(String categoria, String descricao) {
        if (categoria == null || categoria.isBlank()) {
            return categorizarAutomaticamente(descricao);
        }
        String limpa = categoria.replaceAll("[\\p{Cntrl}]+", " ").trim();
        return limpa.length() > 50 ? limpa.substring(0, 50) : limpa;
    }

    private String sanitizarIdExterno(String id) {
        if (id == null) return "";
        String limpo = id.replaceAll("[^A-Za-z0-9._:\\-]", "").trim();
        return limpo.length() > 120 ? limpo.substring(0, 120) : limpo;
    }

    private boolean pareceCabecalho(List<String> colunas) {
        String joined = String.join(" ", colunas).toLowerCase(Locale.ROOT);
        return joined.contains("data") || joined.contains("date")
                || joined.contains("valor") || joined.contains("amount")
                || joined.contains("descri") || joined.contains("title");
    }

    private List<String> dividirLinhaCsv(String linha, char sep) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean emAspas = false;
        for (int i = 0; i < linha.length(); i++) {
            char c = linha.charAt(i);
            if (c == '"') {
                emAspas = !emAspas;
            } else if (c == sep && !emAspas) {
                out.add(sb.toString().trim());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        out.add(sb.toString().trim());
        return out;
    }

    private int contarChar(String texto, char alvo) {
        int count = 0;
        for (int i = 0; i < texto.length(); i++) {
            if (texto.charAt(i) == alvo) count++;
        }
        return count;
    }

    private LocalDate parsearDataOfx(String raw) {
        if (raw == null || raw.length() < 8) return null;
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() < 8) return null;
        try {
            return LocalDate.parse(digits.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private LocalDate parsearDataCsv(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String limpo = raw.replace("\"", "").trim();
        if (limpo.length() > 10 && limpo.contains("T")) {
            limpo = limpo.substring(0, 10);
        }
        List<DateTimeFormatter> formatos = List.of(
                DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("dd-MM-yyyy")
        );
        for (DateTimeFormatter fmt : formatos) {
            try {
                return LocalDate.parse(limpo, fmt);
            } catch (DateTimeParseException ignored) {}
        }
        return null;
    }

    private BigDecimal parsearNumeroFlexivel(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String limpo = raw.replace("R$", "").replace("\"", "").replace(" ", "").trim();
        if (limpo.isEmpty()) return null;
        if (limpo.contains(",") && limpo.contains(".")) {
            if (limpo.lastIndexOf(',') > limpo.lastIndexOf('.')) {
                limpo = limpo.replace(".", "").replace(",", ".");
            } else {
                limpo = limpo.replace(",", "");
            }
        } else if (limpo.contains(",")) {
            limpo = limpo.replace(",", ".");
        }
        try {
            return new BigDecimal(limpo);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String gerarHashDeterministic(String entrada) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(entrada.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }

    private Usuario exigirUsuarioAutenticado() {
        Usuario usuario = AuthService.obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        return usuario;
    }
}

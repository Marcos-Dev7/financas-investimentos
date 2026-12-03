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
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
    public static final int MAX_PDF_PAGINAS = 25;

    private static final Pattern OFX_BLOCO_PATTERN = Pattern.compile("(?is)<STMTTRN>(.*?)</STMTTRN>");
    private static final Pattern OFX_TAG_VALOR_PATTERN = Pattern.compile("(?im)<([A-Z0-9_]+)>([^<\\r\\n]+)");
    private static final Pattern PDF_DATA_EXTENSO_PATTERN = Pattern.compile("(?iu)\\b(\\d{1,2})\\s+(JAN|FEV|MAR|ABR|MAI|JUN|JUL|AGO|SET|OUT|NOV|DEZ)(?:\\s+(20\\d{2}))?\\b");
    private static final Pattern PDF_DATA_NUMERICA_PATTERN = Pattern.compile("\\b(\\d{2}/\\d{2}(?:/\\d{2,4})?)\\b");
    private static final Pattern PDF_VALOR_PATTERN = Pattern.compile("([+-]?\\s*(?:R\\$\\s*)?(?:\\d{1,3}(?:\\.\\d{3})*|\\d+),\\d{2})(?:\\s*([DCdc])\\b)?");
    private static final Map<String, Integer> MESES_ABREV = Map.ofEntries(
            Map.entry("JAN", 1), Map.entry("FEV", 2), Map.entry("MAR", 3),
            Map.entry("ABR", 4), Map.entry("MAI", 5), Map.entry("JUN", 6),
            Map.entry("JUL", 7), Map.entry("AGO", 8), Map.entry("SET", 9),
            Map.entry("OUT", 10), Map.entry("NOV", 11), Map.entry("DEZ", 12)
    );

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
            throw new IllegalArgumentException("Selecione um arquivo CSV, OFX ou PDF não vazio.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Arquivo muito grande. O limite máximo é de 1 MB.");
        }

        String nome = (file.getOriginalFilename() != null ? file.getOriginalFilename() : "").toLowerCase(Locale.ROOT);
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Não foi possível ler o conteúdo do arquivo enviado.");
        }

        boolean assinaturaPdf = bytes.length >= 5
                && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-';
        boolean isPdf = assinaturaPdf || nome.endsWith(".pdf");

        String origem;
        List<ItemImportadoPreviewDTO> extraidos;
        if (isPdf) {
            if (!assinaturaPdf) {
                throw new IllegalArgumentException("Arquivo PDF inválido ou corrompido.");
            }
            origem = "PDF";
            extraidos = parsearPdf(bytes);
        } else {
            String conteudo = new String(bytes, StandardCharsets.UTF_8);
            if (conteudo.contains("\u0000")) {
                throw new IllegalArgumentException("Formato de arquivo inválido (conteúdo binário não suportado).");
            }
            boolean isOfx = nome.endsWith(".ofx") || conteudo.toUpperCase(Locale.ROOT).contains("<OFX>") || conteudo.toUpperCase(Locale.ROOT).contains("OFXHEADER:");
            if (!isOfx && !nome.endsWith(".csv") && !conteudo.contains(",") && !conteudo.contains(";")) {
                throw new IllegalArgumentException("Envie um arquivo válido nos formatos .csv, .ofx ou .pdf.");
            }
            origem = isOfx ? "OFX" : "CSV";
            extraidos = isOfx ? parsearOfx(conteudo) : parsearCsv(conteudo);
        }

        if (extraidos.isEmpty()) {
            throw new IllegalArgumentException("Nenhuma transação válida foi encontrada no arquivo.");
        }

        List<String> ids = extraidos.stream().map(ItemImportadoPreviewDTO::externalTxId).toList();
        Set<String> jaImportados = transacaoImportadaRepository.findExistingExternalIds(usuario.getId(), origem, ids);

        return enriquecerPreviasComConciliacao(usuario, extraidos, jaImportados, despesaRepository);
    }

    public List<ItemImportadoPreviewDTO> enriquecerPreviasComConciliacao(
            Usuario usuario,
            List<ItemImportadoPreviewDTO> extraidos,
            Set<String> jaImportados,
            DespesaRepository repoDespesas) {
        Map<String, List<Despesa>> cacheDespesasPorMesAno = new HashMap<>();

        return extraidos.stream()
                .map(item -> {
                    boolean jaImp = jaImportados.contains(item.externalTxId());
                    boolean transfInterna = item.transferenciaInterna() || ehTransferenciaPropria(usuario, item.descricao());
                    Long conciliarId = null;
                    String conciliarDesc = null;

                    if (!jaImp && !transfInterna && "DESPESA".equals(item.tipo()) && item.data() != null && repoDespesas != null) {
                        Mes mesItem = Mes.values()[item.data().getMonthValue() - 1];
                        int anoItem = item.data().getYear();
                        String chaveMesAno = mesItem.name() + "|" + anoItem;
                        List<Despesa> doMes = cacheDespesasPorMesAno.computeIfAbsent(chaveMesAno, k ->
                                Optional.ofNullable(repoDespesas.findByMesAndAnoAndUsuarioId(mesItem, anoItem, usuario.getId())).orElse(List.of())
                        );
                        Despesa match = buscarDespesaPendenteCompativel(doMes, item.valor(), item.descricao());
                        if (match != null) {
                            conciliarId = match.getId();
                            conciliarDesc = match.getDescricao() + " (R$ " + String.format(Locale.ROOT, "%.2f", match.getValor()).replace(".", ",") + ")";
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
                            transfInterna,
                            conciliarId,
                            conciliarDesc
                    );
                })
                .toList();
    }

    private Despesa buscarDespesaPendenteCompativel(List<Despesa> despesasMes, BigDecimal valorAlvo, String descricaoItem) {
        if (despesasMes == null || despesasMes.isEmpty() || valorAlvo == null) {
            return null;
        }
        String descNorm = normalizarParaComparacao(descricaoItem);
        Despesa primeiroMatchValor = null;

        for (Despesa d : despesasMes) {
            if (Boolean.TRUE.equals(d.getIsPaga()) || d.getValor() == null) {
                continue;
            }
            if (d.getValor().subtract(valorAlvo).abs().compareTo(new BigDecimal("0.05")) <= 0) {
                if (primeiroMatchValor == null) {
                    primeiroMatchValor = d;
                }
                String dNorm = normalizarParaComparacao(d.getDescricao());
                if (!dNorm.isEmpty() && (descNorm.contains(dNorm) || dNorm.contains(descNorm))) {
                    return d;
                }
            }
        }
        return primeiroMatchValor;
    }

    public static boolean ehTransferenciaPropria(Usuario usuario, String texto) {
        if (texto == null || texto.isBlank()) {
            return false;
        }
        String normTexto = normalizarParaComparacao(texto);
        if (normTexto.contains("TRANSFERENCIA ENTRE CONTAS") || normTexto.contains("MESMA TITULARIDADE")) {
            return true;
        }
        if (usuario == null || usuario.getNome() == null || usuario.getNome().isBlank()) {
            return false;
        }
        String normNome = normalizarParaComparacao(usuario.getNome());
        if (normNome.length() >= 6 && normTexto.contains(normNome)) {
            return true;
        }
        List<String> tokens = Arrays.stream(normNome.split(" "))
                .filter(t -> t.length() >= 3 && !Set.of("DAS", "DOS", "DEL").contains(t))
                .toList();
        if (tokens.size() >= 2) {
            long matches = tokens.stream().filter(normTexto::contains).count();
            return matches >= 2 && (normTexto.contains("PIX") || normTexto.contains("TRANSF") || normTexto.contains("TED"));
        }
        return false;
    }

    private static String normalizarParaComparacao(String texto) {
        if (texto == null) return "";
        return texto.toUpperCase(Locale.ROOT)
                .replace("Á", "A").replace("À", "A").replace("Ã", "A").replace("Â", "A")
                .replace("É", "E").replace("Ê", "E")
                .replace("Í", "I")
                .replace("Ó", "O").replace("Ô", "O").replace("Õ", "O")
                .replace("Ú", "U").replace("Ç", "C")
                .replaceAll("[^A-Z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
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
                Saldo saldo = new Saldo(descLimpa, item.valor(), mes, ano, Boolean.TRUE.equals(item.isFixa()), !Boolean.FALSE.equals(item.isPaga()));
                saldo.setUsuario(usuario);
                saldoId = saldoRepository.save(saldo).getId();
            } else if (item.conciliarDespesaId() != null) {
                Despesa existente = despesaRepository.findByIdAndUsuarioId(item.conciliarDespesaId(), usuario.getId())
                        .orElse(null);
                if (existente != null) {
                    existente.pagar();
                    despesaId = despesaRepository.save(existente).getId();
                } else {
                    despesaId = criarESalvarDespesaImportada(usuario, descLimpa, mes, ano, item, catLimpa);
                }
            } else {
                despesaId = criarESalvarDespesaImportada(usuario, descLimpa, mes, ano, item, catLimpa);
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

    private Long criarESalvarDespesaImportada(Usuario usuario, String descLimpa, Mes mes, int ano, ConfirmarImportacaoItemDTO item, String catLimpa) {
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
        if (!Boolean.FALSE.equals(item.isPaga())) {
            despesa.pagar();
        }
        return despesaRepository.save(despesa).getId();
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

    protected List<ItemImportadoPreviewDTO> parsearPdf(byte[] bytes) {
        try (PDDocument documento = Loader.loadPDF(bytes)) {
            if (documento.isEncrypted()) {
                throw new IllegalArgumentException("PDF protegido por senha não é suportado. Exporte sem senha ou use CSV/OFX.");
            }
            int totalPaginas = documento.getNumberOfPages();
            if (totalPaginas <= 0) {
                throw new IllegalArgumentException("O arquivo PDF não contém páginas legíveis.");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setStartPage(1);
            stripper.setEndPage(Math.min(totalPaginas, MAX_PDF_PAGINAS));
            String texto = stripper.getText(documento);
            if (texto == null || texto.isBlank()) {
                throw new IllegalArgumentException("Não foi possível extrair texto deste PDF (PDF digitalizado como imagem não é suportado). Use o PDF original do banco, CSV ou OFX.");
            }
            return parsearTextoExtratoPdf(texto);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (IOException e) {
            throw new IllegalArgumentException("Não foi possível ler o arquivo PDF. Verifique se não está corrompido ou protegido.");
        }
    }

    protected List<ItemImportadoPreviewDTO> parsearTextoExtratoPdf(String texto) {
        String[] linhas = texto.replace("\r\n", "\n").replace("\r", "\n").split("\n");
        int anoReferencia = detectarAnoReferenciaPdf(texto);
        LocalDate dataContexto = null;
        Boolean secaoReceita = null;
        List<String> bufferDesc = new ArrayList<>();
        Map<String, Integer> ocorrenciasHash = new HashMap<>();
        List<ItemImportadoPreviewDTO> resultado = new ArrayList<>();

        for (String linhaBruta : linhas) {
            if (resultado.size() >= MAX_ITENS_POR_ARQUIVO) {
                break;
            }
            String linha = linhaBruta == null ? "" : linhaBruta.replaceAll("\\s+", " ").trim();
            if (linha.isEmpty()) {
                continue;
            }

            String lower = linha.toLowerCase(Locale.ROOT);
            if (lower.contains("total de entradas")) {
                secaoReceita = Boolean.TRUE;
                bufferDesc.clear();
                continue;
            }
            if (lower.contains("total de saídas") || lower.contains("total de saidas")) {
                secaoReceita = Boolean.FALSE;
                bufferDesc.clear();
                continue;
            }

            DataMatch dataMatch = extrairDataLinhaPdf(linha, anoReferencia);
            ValorMatch valorMatch = extrairUltimoValorPdf(linha);

            if (dataMatch != null && valorMatch == null) {
                dataContexto = dataMatch.data();
                bufferDesc.clear();
                String resto = linha.replace(dataMatch.textoRaw(), "").trim();
                if (!resto.isEmpty() && !ehLinhaIgnoravelPdf(resto.toLowerCase(Locale.ROOT))) {
                    bufferDesc.add(resto);
                }
                continue;
            }

            if (ehLinhaIgnoravelPdf(lower)) {
                bufferDesc.clear();
                continue;
            }

            if (valorMatch == null) {
                if (bufferDesc.size() >= 2) {
                    bufferDesc.removeFirst();
                }
                bufferDesc.add(linha);
                continue;
            }

            LocalDate dataItem = dataMatch != null ? dataMatch.data() : dataContexto;
            if (dataItem == null) {
                bufferDesc.clear();
                continue;
            }
            if (dataMatch != null) {
                dataContexto = dataMatch.data();
            }

            String parteLinha = removerTrechos(linha, dataMatch != null ? dataMatch.textoRaw() : null, valorMatch.textoRaw());
            List<String> partesDesc = new ArrayList<>();
            if (parteLinha.isBlank() || parteLinha.length() <= 3) {
                partesDesc.addAll(bufferDesc);
            } else {
                if (!bufferDesc.isEmpty()) {
                    partesDesc.addAll(bufferDesc);
                }
                partesDesc.add(parteLinha);
            }
            bufferDesc.clear();

            String descricaoRaw = String.join(" - ", partesDesc).trim();
            if (descricaoRaw.isBlank() || ehLinhaIgnoravelPdf(descricaoRaw.toLowerCase(Locale.ROOT))) {
                continue;
            }

            String descricao = sanitizarDescricao(descricaoRaw);
            BigDecimal valorAbs = valorMatch.valor().abs();
            if (valorAbs.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }

            boolean isReceita = inferirReceitaPdf(descricaoRaw, valorMatch.sinalExplicito(), secaoReceita);
            String chaveBase = dataItem + "|" + valorAbs.toPlainString() + "|" + (isReceita ? "+" : "-") + "|" + descricao.toLowerCase(Locale.ROOT);
            int seq = ocorrenciasHash.merge(chaveBase, 1, Integer::sum);
            String extId = gerarHashDeterministic("PDF|" + chaveBase + "#" + seq);

            resultado.add(new ItemImportadoPreviewDTO(
                    extId,
                    "PDF",
                    descricao,
                    valorAbs,
                    isReceita ? "RECEITA" : "DESPESA",
                    dataItem,
                    categorizarAutomaticamente(descricao),
                    false
            ));
        }

        return resultado;
    }

    private record DataMatch(LocalDate data, String textoRaw) {}

    private record ValorMatch(BigDecimal valor, String textoRaw, String sinalExplicito) {}

    private int detectarAnoReferenciaPdf(String texto) {
        Matcher m = Pattern.compile("\\b(20\\d{2})\\b").matcher(texto);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        return LocalDate.now().getYear();
    }

    private DataMatch extrairDataLinhaPdf(String linha, int anoPadrao) {
        Matcher mNum = PDF_DATA_NUMERICA_PATTERN.matcher(linha);
        if (mNum.find()) {
            String raw = mNum.group(1);
            String[] p = raw.split("/");
            try {
                int dia = Integer.parseInt(p[0]);
                int mes = Integer.parseInt(p[1]);
                int ano = p.length == 3
                        ? (p[2].length() == 2 ? 2000 + Integer.parseInt(p[2]) : Integer.parseInt(p[2]))
                        : anoPadrao;
                return new DataMatch(LocalDate.of(ano, mes, dia), raw);
            } catch (RuntimeException ignored) {}
        }

        Matcher mExt = PDF_DATA_EXTENSO_PATTERN.matcher(linha);
        if (mExt.find()) {
            try {
                int dia = Integer.parseInt(mExt.group(1));
                Integer mes = MESES_ABREV.get(mExt.group(2).toUpperCase(Locale.ROOT));
                int ano = mExt.group(3) != null ? Integer.parseInt(mExt.group(3)) : anoPadrao;
                if (mes != null) {
                    return new DataMatch(LocalDate.of(ano, mes, dia), mExt.group(0));
                }
            } catch (RuntimeException ignored) {}
        }
        return null;
    }

    private ValorMatch extrairUltimoValorPdf(String linha) {
        Matcher m = PDF_VALOR_PATTERN.matcher(linha);
        ValorMatch ultimo = null;
        while (m.find()) {
            String full = m.group(0).trim();
            String num = m.group(1).replace("R$", "").replace(" ", "").trim();
            String sinal = m.group(2) != null ? m.group(2).toUpperCase(Locale.ROOT) : "";
            if (num.startsWith("-")) {
                sinal = "-";
            } else if (num.startsWith("+")) {
                sinal = "+";
            }
            BigDecimal parsed = parsearNumeroFlexivel(num.replace("+", ""));
            if (parsed != null && parsed.compareTo(BigDecimal.ZERO) != 0) {
                ultimo = new ValorMatch(parsed, full, sinal);
            }
        }
        return ultimo;
    }

    private String removerTrechos(String linha, String dataRaw, String valorRaw) {
        String s = linha;
        if (dataRaw != null && !dataRaw.isEmpty()) {
            s = s.replaceFirst(Pattern.quote(dataRaw), " ");
        }
        if (valorRaw != null && !valorRaw.isEmpty()) {
            int idx = s.lastIndexOf(valorRaw);
            if (idx >= 0) {
                s = s.substring(0, idx) + " " + s.substring(idx + valorRaw.length());
            }
        }
        return s.replaceAll("^[\\s|\\-:•]+|[\\s|\\-:•]+$", "").replaceAll("\\s+", " ").trim();
    }

    private boolean ehLinhaIgnoravelPdf(String lower) {
        return lower.contains("saldo inicial")
                || lower.contains("saldo final")
                || lower.contains("saldo anterior")
                || lower.contains("saldo do dia")
                || lower.contains("saldo disponível")
                || lower.contains("saldo disponivel")
                || lower.contains("saldo líquido")
                || lower.contains("saldo liquido")
                || lower.contains("total de entradas")
                || lower.contains("total de saídas")
                || lower.contains("total de saidas")
                || lower.contains("total da fatura")
                || lower.contains("pagamento mínimo")
                || lower.contains("pagamento minimo")
                || lower.contains("rendimento líquido")
                || lower.contains("rendimento liquido")
                || lower.contains("valores em r$")
                || lower.contains("tem alguma dúvida")
                || lower.contains("tem alguma duvida")
                || lower.contains("ouvidoria")
                || lower.contains("nu financeira")
                || lower.contains("nu pagamentos")
                || lower.contains("movimentações")
                || lower.contains("movimentacoes")
                || lower.startsWith("página ")
                || lower.startsWith("pagina ")
                || lower.startsWith("agência")
                || lower.startsWith("agencia")
                || lower.startsWith("conta ")
                || lower.startsWith("cpf ")
                || lower.startsWith("cnpj ");
    }

    private boolean inferirReceitaPdf(String descricaoRaw, String sinalExplicito, Boolean secaoReceita) {
        if ("-".equals(sinalExplicito) || "D".equals(sinalExplicito)) {
            return false;
        }
        if ("+".equals(sinalExplicito) || "C".equals(sinalExplicito)) {
            return true;
        }
        String lower = descricaoRaw.toLowerCase(Locale.ROOT);
        if (lower.contains("recebida") || lower.contains("recebido")
                || lower.contains("salário") || lower.contains("salario")
                || lower.contains("depósito") || lower.contains("deposito")
                || lower.contains("reembolso") || lower.contains("estorno")
                || lower.contains("resgate") || lower.contains("rendimento")
                || lower.contains("dividendo") || lower.contains("crédito em conta")) {
            return true;
        }
        if (lower.contains("enviada") || lower.contains("enviado")
                || lower.contains("compra") || lower.contains("débito") || lower.contains("debito")
                || lower.contains("pagamento") || lower.contains("boleto")
                || lower.contains("fatura") || lower.contains("saque")
                || lower.contains("tarifa") || lower.contains("iof")
                || lower.contains("aplicação") || lower.contains("aplicacao")) {
            return false;
        }
        return Boolean.TRUE.equals(secaoReceita);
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

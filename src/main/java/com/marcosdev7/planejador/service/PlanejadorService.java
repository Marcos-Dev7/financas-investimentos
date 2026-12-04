package com.marcosdev7.planejador.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.domain.Status;
import com.marcosdev7.financas.dto.DespesaResponseDTO;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.financas.service.DespesaService;
import com.marcosdev7.financas.service.SaldoService;
import com.marcosdev7.investimentos.service.MercadoDadosService;
import com.marcosdev7.openfinance.dto.InvestimentoPluggyDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceVisaoDTO;
import com.marcosdev7.openfinance.service.PluggyOpenFinanceService;
import com.marcosdev7.planejador.domain.MetaFinanceira;
import com.marcosdev7.planejador.domain.OrcamentoCategoria;
import com.marcosdev7.planejador.dto.*;
import com.marcosdev7.planejador.repository.MetaFinanceiraRepository;
import com.marcosdev7.planejador.repository.OrcamentoCategoriaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.*;

@Service
public class PlanejadorService {

    private static final BigDecimal CEM = new BigDecimal("100");
    private static final BigDecimal CINQUENTA_PCT = new BigDecimal("0.50");
    private static final BigDecimal TRINTA_PCT = new BigDecimal("0.30");
    private static final BigDecimal VINTE_PCT = new BigDecimal("0.20");
    private static final BigDecimal CDI_PADRAO_ANUAL = new BigDecimal("11.25");

    private final OrcamentoCategoriaRepository orcamentoRepository;
    private final MetaFinanceiraRepository metaRepository;
    private final DespesaRepository despesaRepository;
    private final SaldoRepository saldoRepository;
    private final DespesaService despesaService;
    private final SaldoService saldoService;
    private final PluggyOpenFinanceService pluggyOpenFinanceService;
    private final MercadoDadosService mercadoDadosService;

    public PlanejadorService(
            OrcamentoCategoriaRepository orcamentoRepository,
            MetaFinanceiraRepository metaRepository,
            DespesaRepository despesaRepository,
            SaldoRepository saldoRepository,
            DespesaService despesaService,
            SaldoService saldoService
    ) {
        this(orcamentoRepository, metaRepository, despesaRepository, saldoRepository, despesaService, saldoService, null, null);
    }

    @Autowired
    public PlanejadorService(
            OrcamentoCategoriaRepository orcamentoRepository,
            MetaFinanceiraRepository metaRepository,
            DespesaRepository despesaRepository,
            SaldoRepository saldoRepository,
            DespesaService despesaService,
            SaldoService saldoService,
            PluggyOpenFinanceService pluggyOpenFinanceService,
            MercadoDadosService mercadoDadosService
    ) {
        this.orcamentoRepository = orcamentoRepository;
        this.metaRepository = metaRepository;
        this.despesaRepository = despesaRepository;
        this.saldoRepository = saldoRepository;
        this.despesaService = despesaService;
        this.saldoService = saldoService;
        this.pluggyOpenFinanceService = pluggyOpenFinanceService;
        this.mercadoDadosService = mercadoDadosService;
    }

    public ResumoPlanejadorResponseDTO obterResumo(Mes mes, Integer ano) {
        Usuario usuario = exigirUsuarioAutenticado();
        int anoAlvo = ano != null ? ano : YearMonth.now().getYear();

        BigDecimal receitaLancada = saldoRepository.findByMesAndAnoAndUsuarioId(mes, anoAlvo, usuario.getId())
                .stream()
                .map(Saldo::getValor)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal receitaPrevia = Optional.ofNullable(
                saldoService.somarPreviaReceitasFixasMes(mes, anoAlvo)
        ).orElse(BigDecimal.ZERO);
        BigDecimal receitaTotal = receitaLancada.add(receitaPrevia);

        List<Despesa> despesasReais = Optional.ofNullable(
                despesaRepository.findByMesAndAnoAndUsuarioId(mes, anoAlvo, usuario.getId())
        ).orElse(List.of());

        List<DespesaResponseDTO> previas = Optional.ofNullable(
                despesaService.listarPreviasMes(mes, anoAlvo)
        ).orElse(List.of());

        Map<String, BigDecimal> gastoPorCategoria = new HashMap<>();
        BigDecimal gastosTotais = BigDecimal.ZERO;

        for (Despesa d : despesasReais) {
            BigDecimal val = d.getValor() != null ? d.getValor() : BigDecimal.ZERO;
            gastosTotais = gastosTotais.add(val);
            String chaveCat = OrcamentoCategoria.normalizarCategoria(d.getCategoria() != null ? d.getCategoria() : "Outros");
            gastoPorCategoria.merge(chaveCat, val, BigDecimal::add);
        }

        for (DespesaResponseDTO p : previas) {
            BigDecimal val = p.valor() != null ? p.valor() : BigDecimal.ZERO;
            gastosTotais = gastosTotais.add(val);
            String chaveCat = OrcamentoCategoria.normalizarCategoria(p.categoria() != null ? p.categoria() : "Outros");
            gastoPorCategoria.merge(chaveCat, val, BigDecimal::add);
        }

        List<OrcamentoCategoria> orcamentosSalvos = orcamentoRepository
                .findByUsuarioIdAndMesAndAnoOrderByCategoriaAsc(usuario.getId(), mes, anoAlvo);

        List<OrcamentoItemResponseDTO> itensOrcamento = new ArrayList<>(orcamentosSalvos.size());
        BigDecimal totalOrcado = BigDecimal.ZERO;

        for (OrcamentoCategoria orc : orcamentosSalvos) {
            BigDecimal limite = orc.getLimiteValor();
            totalOrcado = totalOrcado.add(limite);
            BigDecimal gastoAtual = gastoPorCategoria.getOrDefault(orc.getCategoriaNormalizada(), BigDecimal.ZERO);
            BigDecimal percentualUso = limite.compareTo(BigDecimal.ZERO) > 0
                    ? gastoAtual.multiply(CEM).divide(limite, 1, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            String nivelAlerta;
            if (percentualUso.compareTo(CEM) >= 0) {
                nivelAlerta = "ESTOURADO";
            } else if (percentualUso.compareTo(new BigDecimal("75")) >= 0) {
                nivelAlerta = "ATENCAO";
            } else {
                nivelAlerta = "SAUDAVEL";
            }

            itensOrcamento.add(new OrcamentoItemResponseDTO(
                    orc.getId(),
                    orc.getCategoria(),
                    orc.getMes(),
                    orc.getAno(),
                    limite,
                    gastoAtual,
                    percentualUso,
                    nivelAlerta
            ));
        }

        return new ResumoPlanejadorResponseDTO(
                mes,
                anoAlvo,
                receitaTotal,
                gastosTotais,
                totalOrcado,
                receitaTotal.multiply(CINQUENTA_PCT).setScale(2, RoundingMode.HALF_UP),
                receitaTotal.multiply(TRINTA_PCT).setScale(2, RoundingMode.HALF_UP),
                receitaTotal.multiply(VINTE_PCT).setScale(2, RoundingMode.HALF_UP),
                itensOrcamento
        );
    }

    @Transactional
    public OrcamentoItemResponseDTO salvarOrcamento(OrcamentoRequestDTO dto) {
        Usuario usuario = exigirUsuarioAutenticado();
        String normalizada = OrcamentoCategoria.normalizarCategoria(dto.categoria());
        if (normalizada.isBlank()) {
            throw new IllegalArgumentException("Informe uma categoria válida para o orçamento.");
        }

        OrcamentoCategoria orcamento = orcamentoRepository
                .findByUsuarioIdAndCategoriaNormalizadaAndMesAndAno(usuario.getId(), normalizada, dto.mes(), dto.ano())
                .map(existente -> {
                    existente.atualizarLimite(dto.categoria(), dto.limiteValor());
                    return existente;
                })
                .orElseGet(() -> new OrcamentoCategoria(usuario, dto.categoria(), dto.mes(), dto.ano(), dto.limiteValor()));

        OrcamentoCategoria salvo = orcamentoRepository.save(orcamento);
        return obterResumo(salvo.getMes(), salvo.getAno()).orcamentos().stream()
                .filter(o -> o.id().equals(salvo.getId()))
                .findFirst()
                .orElse(new OrcamentoItemResponseDTO(
                        salvo.getId(), salvo.getCategoria(), salvo.getMes(), salvo.getAno(),
                        salvo.getLimiteValor(), BigDecimal.ZERO, BigDecimal.ZERO, "SAUDAVEL"
                ));
    }

    @Transactional
    public void removerOrcamento(Long id) {
        Usuario usuario = exigirUsuarioAutenticado();
        OrcamentoCategoria orcamento = orcamentoRepository.findByIdAndUsuarioId(id, usuario.getId())
                .orElseThrow();
        orcamentoRepository.delete(orcamento);
    }

    public List<MetaFinanceiraResponseDTO> listarMetas() {
        Usuario usuario = exigirUsuarioAutenticado();
        List<MetaFinanceira> metas = metaRepository.findByUsuarioIdOrderByConcluidaAscCriadoEmDesc(usuario.getId());
        BigDecimal saldoCdb = metas.stream().anyMatch(m -> Boolean.TRUE.equals(m.getVincularReservaCdb()))
                ? consultarSaldoCdbOpenFinance()
                : null;
        double taxaMensalLiquida = resolverTaxaMensalLiquidaCdi();
        return metas.stream()
                .map(m -> paraMetaDTO(m, saldoCdb, taxaMensalLiquida))
                .toList();
    }

    @Transactional
    public MetaFinanceiraResponseDTO criarMeta(MetaFinanceiraRequestDTO dto) {
        Usuario usuario = exigirUsuarioAutenticado();
        MetaFinanceira meta = new MetaFinanceira(
                usuario,
                dto.titulo(),
                dto.valorAlvo(),
                dto.valorAtual(),
                dto.aporteMensalDesejado(),
                dto.vincularReservaCdb()
        );
        MetaFinanceira salva = metaRepository.save(meta);
        BigDecimal saldoCdb = Boolean.TRUE.equals(salva.getVincularReservaCdb()) ? consultarSaldoCdbOpenFinance() : null;
        return paraMetaDTO(salva, saldoCdb, resolverTaxaMensalLiquidaCdi());
    }

    @Transactional
    public MetaFinanceiraResponseDTO atualizarMeta(Long id, MetaFinanceiraRequestDTO dto) {
        Usuario usuario = exigirUsuarioAutenticado();
        MetaFinanceira meta = metaRepository.findByIdAndUsuarioId(id, usuario.getId())
                .orElseThrow();
        meta.atualizarMeta(
                dto.titulo(),
                dto.valorAlvo(),
                dto.valorAtual(),
                dto.aporteMensalDesejado(),
                dto.vincularReservaCdb()
        );
        MetaFinanceira salva = metaRepository.save(meta);
        BigDecimal saldoCdb = Boolean.TRUE.equals(salva.getVincularReservaCdb()) ? consultarSaldoCdbOpenFinance() : null;
        return paraMetaDTO(salva, saldoCdb, resolverTaxaMensalLiquidaCdi());
    }

    @Transactional
    public MetaFinanceiraResponseDTO registrarAporte(Long id, AporteMetaRequestDTO dto) {
        Usuario usuario = exigirUsuarioAutenticado();
        MetaFinanceira meta = metaRepository.findByIdAndUsuarioId(id, usuario.getId())
                .orElseThrow();
        meta.registrarAporte(dto.valor());
        MetaFinanceira salva = metaRepository.save(meta);
        BigDecimal saldoCdb = Boolean.TRUE.equals(salva.getVincularReservaCdb()) ? consultarSaldoCdbOpenFinance() : null;
        return paraMetaDTO(salva, saldoCdb, resolverTaxaMensalLiquidaCdi());
    }

    @Transactional
    public void removerMeta(Long id) {
        Usuario usuario = exigirUsuarioAutenticado();
        MetaFinanceira meta = metaRepository.findByIdAndUsuarioId(id, usuario.getId())
                .orElseThrow();
        metaRepository.delete(meta);
    }

    public List<ProjecaoMesResponseDTO> projetarProximosMeses(int quantidadeMeses) {
        Usuario usuario = exigirUsuarioAutenticado();
        int totalMeses = Math.max(1, Math.min(12, quantidadeMeses));
        YearMonth ymAtual = obterMesAnoAtual();

        List<ProjecaoMesResponseDTO> projecao = new ArrayList<>(totalMeses);

        for (int i = 0; i < totalMeses; i++) {
            YearMonth ym = ymAtual.plusMonths(i);
            Mes mes = Mes.values()[ym.getMonthValue() - 1];
            int ano = ym.getYear();

            BigDecimal receitaLancada = saldoRepository
                    .findByMesAndAnoAndUsuarioId(mes, ano, usuario.getId())
                    .stream()
                    .map(Saldo::getValor)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal receitaPreviaFixa = (i > 0 && i <= 12)
                    ? Optional.ofNullable(saldoService.somarPreviaReceitasFixasMes(mes, ano)).orElse(BigDecimal.ZERO)
                    : BigDecimal.ZERO;

            BigDecimal receitaPrevista = receitaLancada.add(receitaPreviaFixa);

            BigDecimal despesasLancadas = Optional.ofNullable(
                    despesaRepository.somarTotalPorMesEAnoEUsuario(mes, ano, usuario.getId())
            ).orElse(BigDecimal.ZERO);

            BigDecimal previasFixas = (i > 0 && i <= 12)
                    ? Optional.ofNullable(despesaService.somarPreviasFixasMes(mes, ano)).orElse(BigDecimal.ZERO)
                    : BigDecimal.ZERO;

            BigDecimal totalDespesas = despesasLancadas.add(previasFixas);
            BigDecimal saldoProjetado = receitaPrevista.subtract(totalDespesas);

            Status status;
            if (saldoProjetado.compareTo(BigDecimal.ZERO) < 0) {
                status = Status.DEFICIT;
            } else if (saldoProjetado.compareTo(BigDecimal.ZERO) == 0) {
                status = Status.LIMITE;
            } else {
                status = Status.POSITIVO;
            }

            projecao.add(new ProjecaoMesResponseDTO(
                    mes,
                    ano,
                    receitaPrevista,
                    despesasLancadas,
                    previasFixas,
                    totalDespesas,
                    saldoProjetado,
                    status.name()
            ));
        }

        return projecao;
    }

    protected YearMonth obterMesAnoAtual() {
        return YearMonth.now();
    }

    private MetaFinanceiraResponseDTO paraMetaDTO(MetaFinanceira meta, BigDecimal saldoCdbOpenFinance, double taxaMensalLiquida) {
        boolean vinculadaCdb = Boolean.TRUE.equals(meta.getVincularReservaCdb());
        BigDecimal valorAtualEfetivo = (vinculadaCdb && saldoCdbOpenFinance != null)
                ? saldoCdbOpenFinance
                : meta.getValorAtual();
        boolean concluidaEfetiva = valorAtualEfetivo.compareTo(meta.getValorAlvo()) >= 0;

        BigDecimal pct = meta.getValorAlvo().compareTo(BigDecimal.ZERO) > 0
                ? valorAtualEfetivo.multiply(CEM).divide(meta.getValorAlvo(), 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        if (pct.compareTo(CEM) > 0) {
            pct = CEM;
        }

        Integer mesesRestantes = null;
        Integer mesesComJuros = null;
        if (concluidaEfetiva) {
            mesesRestantes = 0;
            mesesComJuros = 0;
        } else if (meta.getAporteMensalDesejado() != null
                && meta.getAporteMensalDesejado().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal restante = meta.getValorAlvo().subtract(valorAtualEfetivo).max(BigDecimal.ZERO);
            mesesRestantes = restante.divide(meta.getAporteMensalDesejado(), 0, RoundingMode.CEILING).intValue();
            mesesComJuros = simularMesesComJurosCompostos(
                    valorAtualEfetivo.doubleValue(),
                    meta.getValorAlvo().doubleValue(),
                    meta.getAporteMensalDesejado().doubleValue(),
                    taxaMensalLiquida
            );
        }

        return new MetaFinanceiraResponseDTO(
                meta.getId(),
                meta.getTitulo(),
                meta.getValorAlvo(),
                valorAtualEfetivo,
                meta.getAporteMensalDesejado(),
                pct,
                mesesRestantes,
                mesesComJuros,
                vinculadaCdb,
                concluidaEfetiva
        );
    }

    private int simularMesesComJurosCompostos(double atual, double alvo, double aporteMensal, double taxaMensal) {
        if (atual >= alvo) return 0;
        if (aporteMensal <= 0 && taxaMensal <= 0) return 0;
        double saldo = atual;
        int meses = 0;
        while (saldo < alvo && meses < 600) {
            saldo = saldo * (1.0 + taxaMensal) + aporteMensal;
            meses++;
        }
        return meses;
    }

    private double resolverTaxaMensalLiquidaCdi() {
        BigDecimal cdiAnual = CDI_PADRAO_ANUAL;
        if (mercadoDadosService != null) {
            try {
                var ind = mercadoDadosService.obterIndicadoresBcb();
                if (ind != null && ind.cdiAnual() != null && ind.cdiAnual().compareTo(BigDecimal.ZERO) > 0) {
                    cdiAnual = ind.cdiAnual();
                }
            } catch (Exception ignored) {}
        }
        double taxaMensalBruta = Math.pow(1.0 + (cdiAnual.doubleValue() / 100.0), 1.0 / 12.0) - 1.0;
        return taxaMensalBruta * 0.85;
    }

    private BigDecimal consultarSaldoCdbOpenFinance() {
        if (pluggyOpenFinanceService == null) {
            return null;
        }
        try {
            OpenFinanceVisaoDTO visao = pluggyOpenFinanceService.obterVisaoCompleta();
            if (visao == null || visao.investimentos() == null) {
                return null;
            }
            return visao.investimentos().stream()
                    .filter(inv -> inv.saldo() != null && inv.saldo().compareTo(BigDecimal.ZERO) > 0)
                    .filter(this::isLiquidezCdb)
                    .map(InvestimentoPluggyDTO::saldo)
                    .reduce(BigDecimal.ZERO, BigDecimal::add)
                    .setScale(2, RoundingMode.HALF_UP);
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean isLiquidezCdb(InvestimentoPluggyDTO inv) {
        String tipo = (inv.tipo() != null ? inv.tipo() : "").toUpperCase(Locale.ROOT);
        String subtipo = (inv.subtipo() != null ? inv.subtipo() : "").toUpperCase(Locale.ROOT);
        String nome = (inv.nome() != null ? inv.nome() : "").toUpperCase(Locale.ROOT);
        if ("TREASURY".equals(tipo) || nome.contains("TESOURO")) return false;
        if ("REAL_ESTATE_FUND".equals(tipo) || subtipo.contains("FII")) return false;
        return !"STOCK".equals(tipo) && !"EQUITY".equals(tipo) && !"ETF".equals(tipo) && !"BDR".equals(tipo);
    }

    private Usuario exigirUsuarioAutenticado() {
        Usuario usuario = AuthService.obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        return usuario;
    }
}

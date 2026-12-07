package com.marcosdev7.investimentos.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.service.CalculoService;
import com.marcosdev7.investimentos.domain.EstrategiaCarteira;
import com.marcosdev7.investimentos.domain.PerfilRiscoInvestimento;
import com.marcosdev7.investimentos.dto.*;
import com.marcosdev7.investimentos.repository.EstrategiaCarteiraRepository;
import com.marcosdev7.openfinance.dto.InvestimentoPluggyDTO;
import com.marcosdev7.openfinance.dto.OpenFinanceVisaoDTO;
import com.marcosdev7.openfinance.service.PluggyOpenFinanceService;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class InvestimentosService {

    private static final BigDecimal CEM = new BigDecimal("100");
    private static final BigDecimal APORTE_PADRAO = new BigDecimal("500.00");
    private static final BigDecimal LIMITE_ISENCAO_IR_ACOES = new BigDecimal("19500.00");
    private static final Pattern TICKER_B3_11_PATTERN = Pattern.compile("\\b([A-Z]{4}11B?)\\b");
    private static final Pattern TICKER_ACAO_PATTERN = Pattern.compile("\\b([A-Z]{4}(?:[3-8]|3[45]|11))\\b");

    private final EstrategiaCarteiraRepository estrategiaRepository;
    private final DespesaRepository despesaRepository;
    private final CalculoService calculoService;
    private final PluggyOpenFinanceService pluggyOpenFinanceService;
    private final MercadoDadosService mercadoDadosService;

    @Value("${app.pluggy.allowed-email:}")
    private String pluggyAllowedEmail;

    public List<PerfilEstrategiaSugeridaDTO> listarPerfisDisponiveis() {
        exigirUsuarioPro();
        return Arrays.stream(PerfilRiscoInvestimento.values())
                .map(PerfilEstrategiaSugeridaDTO::de)
                .toList();
    }

    public CarteiraInvestimentosResponseDTO obterResumoCarteira(BigDecimal aporteOpcional) {
        Usuario usuario = exigirUsuarioPro();
        EstrategiaCarteira estrategia = estrategiaRepository.findByUsuarioId(usuario.getId())
                .orElseGet(() -> new EstrategiaCarteira(usuario.getId()));
        PerfilRiscoInvestimento perfilAtivo = estrategia.getPerfilRisco() != null
                ? estrategia.getPerfilRisco()
                : PerfilRiscoInvestimento.MODERADO;

        YearMonth ym = obterMesAnoAtual();
        Mes mesAtual = Mes.values()[ym.getMonthValue() - 1];
        int anoAtual = ym.getYear();

        BigDecimal gastoFixoMensal = Optional.ofNullable(
                despesaRepository.findByMesAndAnoAndUsuarioId(mesAtual, anoAtual, usuario.getId())
        ).orElse(List.of()).stream()
                .filter(d -> Boolean.TRUE.equals(d.getIsFixa()) && d.getValor() != null)
                .map(Despesa::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal reservaIdealCdb = gastoFixoMensal.multiply(BigDecimal.valueOf(estrategia.getMesesReserva()))
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal aporteConsiderado = resolverAporteMensal(aporteOpcional, mesAtual, anoAtual);

        List<InvestimentoPluggyDTO> ativosPluggy = List.of();
        BigDecimal saldoEmContas = BigDecimal.ZERO;
        try {
            OpenFinanceVisaoDTO visao = pluggyOpenFinanceService.obterVisaoCompleta();
            if (visao != null) {
                ativosPluggy = Optional.ofNullable(visao.investimentos()).orElse(List.of());
                saldoEmContas = Optional.ofNullable(visao.totalSaldoContas()).orElse(BigDecimal.ZERO);
            }
        } catch (Exception e) {
            log.debug("Carteira sem leitura instantânea da Pluggy: {}", e.getMessage());
        }

        BigDecimal saldoLiquidez = BigDecimal.ZERO;
        BigDecimal saldoTesouro = BigDecimal.ZERO;
        BigDecimal saldoFiis = BigDecimal.ZERO;
        BigDecimal saldoAcoes = BigDecimal.ZERO;

        for (InvestimentoPluggyDTO inv : ativosPluggy) {
            BigDecimal saldo = inv.saldo() != null ? inv.saldo() : BigDecimal.ZERO;
            if (saldo.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            switch (classificarInvestimentoPluggy(inv)) {
                case "LIQUIDEZ" -> saldoLiquidez = saldoLiquidez.add(saldo);
                case "TESOURO" -> saldoTesouro = saldoTesouro.add(saldo);
                case "FIIS" -> saldoFiis = saldoFiis.add(saldo);
                default -> saldoAcoes = saldoAcoes.add(saldo);
            }
        }

        BigDecimal saldoTotalCarteira = saldoLiquidez.add(saldoTesouro).add(saldoFiis).add(saldoAcoes);
        BigDecimal faltaReservaCdb = reservaIdealCdb.subtract(saldoLiquidez).max(BigDecimal.ZERO);
        BigDecimal pctReservaCdb = reservaIdealCdb.compareTo(BigDecimal.ZERO) > 0
                ? saldoLiquidez.multiply(CEM).divide(reservaIdealCdb, 1, RoundingMode.HALF_UP).min(CEM)
                : BigDecimal.ZERO;

        List<ClasseAlocacaoDTO> classes = List.of(
                montarClasse("LIQUIDEZ", "CDB & Liquidez Diária", saldoLiquidez, saldoTotalCarteira, estrategia.getPctLiquidez()),
                montarClasse("TESOURO", "Tesouro Direto", saldoTesouro, saldoTotalCarteira, estrategia.getPctTesouro()),
                montarClasse("FIIS", "Fundos Imobiliários (FIIs)", saldoFiis, saldoTotalCarteira, estrategia.getPctFiis()),
                montarClasse("ACOES", "Ações & ETFs B3", saldoAcoes, saldoTotalCarteira, estrategia.getPctAcoes())
        );

        List<String> tickers = Arrays.stream(estrategia.getTickersMonitorados().split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();

        IndicadoresMercadoDTO indicadores = Optional.ofNullable(mercadoDadosService.obterIndicadoresBcb())
                .orElse(new IndicadoresMercadoDTO(null, null, null, null));
        List<AtivoMercadoDTO> radarMercado = Optional.ofNullable(mercadoDadosService.obterRadarMercado(tickers))
                .orElse(List.of());

        List<SugestaoAporteDTO> plano = calcularPlanoAporteMensal(
                perfilAtivo, aporteConsiderado, faltaReservaCdb, pctReservaCdb, classes, radarMercado, indicadores
        );
        List<String> alertas = gerarAlertas(
                perfilAtivo, estrategia, gastoFixoMensal, reservaIdealCdb, saldoLiquidez, faltaReservaCdb, classes, indicadores, radarMercado
        );
        List<OportunidadeMercadoDTO> oportunidades = gerarOportunidadesEstruturadas(
                perfilAtivo, pctReservaCdb, faltaReservaCdb, classes, indicadores, radarMercado
        );
        List<SugestaoVendaTrocaDTO> sugestoesVendaTroca = gerarSugestoesVendaTroca(
                ativosPluggy, classes, radarMercado, saldoTotalCarteira, faltaReservaCdb
        );
        List<PerfilEstrategiaSugeridaDTO> perfisDisponiveis = Arrays.stream(PerfilRiscoInvestimento.values())
                .map(PerfilEstrategiaSugeridaDTO::de)
                .toList();

        BigDecimal rendaPassivaMensal = calcularRendaPassivaMensal(
                saldoLiquidez, saldoTesouro, saldoFiis, saldoAcoes, indicadores, radarMercado
        );
        BigDecimal rendaPassivaAnual = rendaPassivaMensal.multiply(BigDecimal.valueOf(12)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal coberturaFixosPct = gastoFixoMensal.compareTo(BigDecimal.ZERO) > 0
                ? rendaPassivaMensal.multiply(CEM).divide(gastoFixoMensal, 1, RoundingMode.HALF_UP).min(CEM)
                : BigDecimal.ZERO;

        double taxaMensalLiberdade = resolverTaxaMensalLiberdadeFinanceira(indicadores);
        BigDecimal patrimonioLiberdade = gastoFixoMensal.compareTo(BigDecimal.ZERO) > 0
                ? BigDecimal.valueOf(gastoFixoMensal.doubleValue() / taxaMensalLiberdade).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        Integer mesesParaLiberdade = gastoFixoMensal.compareTo(BigDecimal.ZERO) > 0
                ? calcularMesesParaAlvo(saldoTotalCarteira.doubleValue(), patrimonioLiberdade.doubleValue(),
                        aporteConsiderado.doubleValue(), taxaMensalLiberdade)
                : null;

        return new CarteiraInvestimentosResponseDTO(
                perfilAtivo,
                perfilAtivo.getMetodoEstrategia(),
                estrategia.getMesesReserva(),
                estrategia.getPctLiquidez(),
                estrategia.getPctTesouro(),
                estrategia.getPctFiis(),
                estrategia.getPctAcoes(),
                estrategia.getTickersMonitorados(),
                gastoFixoMensal,
                reservaIdealCdb,
                saldoLiquidez,
                faltaReservaCdb,
                pctReservaCdb,
                saldoTotalCarteira,
                saldoEmContas,
                aporteConsiderado,
                rendaPassivaMensal,
                rendaPassivaAnual,
                coberturaFixosPct,
                patrimonioLiberdade,
                mesesParaLiberdade,
                indicadores,
                classes,
                radarMercado,
                plano,
                alertas,
                oportunidades,
                sugestoesVendaTroca,
                perfisDisponiveis
        );
    }

    @Transactional
    public CarteiraInvestimentosResponseDTO salvarEstrategia(EstrategiaCarteiraRequestDTO dto) {
        Usuario usuario = exigirUsuarioPro();
        int soma = dto.pctLiquidez() + dto.pctTesouro() + dto.pctFiis() + dto.pctAcoes();
        if (soma != 100) {
            throw new IllegalArgumentException("A soma dos percentuais da carteira-alvo deve ser exatamente 100% (atual: " + soma + "%).");
        }

        List<String> tickers = MercadoDadosService.sanitizarTickers(
                dto.tickersMonitorados() == null ? List.of() : Arrays.asList(dto.tickersMonitorados().split("[,;\\s]+"))
        );
        String tickersTexto = tickers.isEmpty() ? "MXRF11,HGLG11,ITUB4,BBAS3,IVVB11" : String.join(",", tickers);

        EstrategiaCarteira estrategia = estrategiaRepository.findByUsuarioId(usuario.getId())
                .orElseGet(() -> new EstrategiaCarteira(usuario.getId()));
        PerfilRiscoInvestimento perfil = dto.perfilRisco() != null
                ? dto.perfilRisco()
                : (estrategia.getPerfilRisco() != null ? estrategia.getPerfilRisco() : PerfilRiscoInvestimento.MODERADO);
        estrategia.atualizar(perfil, dto.mesesReserva(), dto.pctLiquidez(), dto.pctTesouro(), dto.pctFiis(), dto.pctAcoes(), tickersTexto);
        estrategiaRepository.save(estrategia);

        return obterResumoCarteira(null);
    }

    @Transactional
    public CarteiraInvestimentosResponseDTO aplicarPerfilRisco(PerfilRiscoInvestimento perfil) {
        Usuario usuario = exigirUsuarioPro();
        PerfilRiscoInvestimento alvo = perfil != null ? perfil : PerfilRiscoInvestimento.MODERADO;
        EstrategiaCarteira estrategia = estrategiaRepository.findByUsuarioId(usuario.getId())
                .orElseGet(() -> new EstrategiaCarteira(usuario.getId()));
        estrategia.aplicarPerfil(alvo, null);
        estrategiaRepository.save(estrategia);
        return obterResumoCarteira(null);
    }

    private BigDecimal resolverAporteMensal(BigDecimal aporteOpcional, Mes mes, int ano) {
        if (aporteOpcional != null && aporteOpcional.compareTo(BigDecimal.ZERO) > 0) {
            return aporteOpcional.min(new BigDecimal("999999999.99")).setScale(2, RoundingMode.HALF_UP);
        }
        try {
            var sobra = calculoService.calculaSobraLivreMes(mes, ano);
            if (sobra != null && sobra.saldoDisponivel() != null && sobra.saldoDisponivel().compareTo(new BigDecimal("50.00")) >= 0) {
                return sobra.saldoDisponivel().setScale(2, RoundingMode.HALF_UP);
            }
        } catch (Exception ignored) {}
        return APORTE_PADRAO;
    }

    private ClasseAlocacaoDTO montarClasse(String chave, String nome, BigDecimal saldoAtual, BigDecimal totalCarteira, Integer pctAlvo) {
        BigDecimal pctAtual = totalCarteira.compareTo(BigDecimal.ZERO) > 0
                ? saldoAtual.multiply(CEM).divide(totalCarteira, 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        BigDecimal desvio = pctAtual.subtract(BigDecimal.valueOf(pctAlvo));
        return new ClasseAlocacaoDTO(chave, nome, saldoAtual, pctAtual, pctAlvo, desvio);
    }

    private List<SugestaoAporteDTO> calcularPlanoAporteMensal(
            PerfilRiscoInvestimento perfil,
            BigDecimal aporteTotal,
            BigDecimal faltaReservaCdb,
            BigDecimal pctReservaCdb,
            List<ClasseAlocacaoDTO> classes,
            List<AtivoMercadoDTO> radar,
            IndicadoresMercadoDTO indicadores
    ) {
        if (aporteTotal.compareTo(BigDecimal.ZERO) <= 0) {
            return List.of();
        }

        List<SugestaoAporteDTO> plano = new ArrayList<>();
        BigDecimal restante = aporteTotal;

        // Prioridade da Reserva de Emergência em CDB varia conforme o perfil de risco (Conservador 80%, Moderado 60%, Arrojado 40%)
        if (faltaReservaCdb.compareTo(new BigDecimal("20.00")) >= 0) {
            BigDecimal fracaoReserva = pctReservaCdb.compareTo(new BigDecimal("50.0")) < 0
                    ? perfil.getFracaoPrioridadeReserva()
                    : perfil.getFracaoPrioridadeReserva().subtract(new BigDecimal("0.15")).max(new BigDecimal("0.25"));
            BigDecimal alocarCdb = aporteTotal.multiply(fracaoReserva).setScale(2, RoundingMode.HALF_UP).min(faltaReservaCdb);
            if (alocarCdb.compareTo(new BigDecimal("10.00")) >= 0) {
                String cdiInfo = indicadores.cdiAnual() != null ? " (CDI hoje " + indicadores.cdiAnual() + "% a.a.)" : "";
                plano.add(new SugestaoAporteDTO(
                        "CDB & Liquidez Diária",
                        "CDB Liquidez Diária 100%+ CDI",
                        "CDB-DI",
                        alocarCdb,
                        null,
                        "Perfil " + perfil.getTitulo() + ": prioridade para Reserva de Emergência" + cdiInfo
                ));
                restante = restante.subtract(alocarCdb);
            }
        }

        if (restante.compareTo(new BigDecimal("10.00")) < 0) {
            return plano;
        }

        List<ClasseAlocacaoDTO> atrasadas = classes.stream()
                .filter(c -> c.desvioPct().compareTo(BigDecimal.ZERO) < 0 && c.pctAlvo() > 0)
                .filter(c -> !"LIQUIDEZ".equals(c.chave()) || plano.isEmpty())
                .sorted(Comparator.comparing(ClasseAlocacaoDTO::desvioPct))
                .toList();

        if (atrasadas.isEmpty()) {
            atrasadas = classes.stream()
                    .filter(c -> c.pctAlvo() > 0)
                    .toList();
        }

        BigDecimal somaPesos = atrasadas.stream()
                .map(c -> c.desvioPct().compareTo(BigDecimal.ZERO) < 0 ? c.desvioPct().abs() : BigDecimal.valueOf(c.pctAlvo()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (somaPesos.compareTo(BigDecimal.ZERO) <= 0) {
            return plano;
        }

        BigDecimal alocado = BigDecimal.ZERO;
        for (int i = 0; i < atrasadas.size(); i++) {
            ClasseAlocacaoDTO c = atrasadas.get(i);
            BigDecimal peso = c.desvioPct().compareTo(BigDecimal.ZERO) < 0 ? c.desvioPct().abs() : BigDecimal.valueOf(c.pctAlvo());
            BigDecimal valor = (i == atrasadas.size() - 1)
                    ? restante.subtract(alocado)
                    : restante.multiply(peso).divide(somaPesos, 2, RoundingMode.HALF_UP);
            if (valor.compareTo(new BigDecimal("10.00")) < 0) {
                continue;
            }
            alocado = alocado.add(valor);
            plano.add(montarSugestaoParaClasse(c, valor, radar));
        }

        return plano;
    }

    private SugestaoAporteDTO montarSugestaoParaClasse(ClasseAlocacaoDTO classe, BigDecimal valor, List<AtivoMercadoDTO> radar) {
        if ("LIQUIDEZ".equals(classe.chave())) {
            return new SugestaoAporteDTO(
                    classe.nome(),
                    "CDB / Caixinha 100% CDI",
                    "CDB-DI",
                    valor,
                    null,
                    "Equilibrar classe Liquidez (" + classe.pctAtual() + "% atual vs " + classe.pctAlvo() + "% alvo)"
            );
        }
        if ("TESOURO".equals(classe.chave())) {
            AtivoMercadoDTO melhorTesouro = radar.stream()
                    .filter(a -> "Tesouro Direto".equals(a.classe()))
                    .max(Comparator.comparing(a -> a.dividendYield12m() != null ? a.dividendYield12m() : BigDecimal.ZERO))
                    .orElse(null);
            String titulo = melhorTesouro != null ? melhorTesouro.ticker() : "Tesouro IPCA+ / Selic";
            String motivo = melhorTesouro != null
                    ? melhorTesouro.observacao() + " • classe abaixo da meta (" + classe.pctAtual() + "% vs " + classe.pctAlvo() + "%)"
                    : "Reequilibrar classe Tesouro (" + classe.pctAtual() + "% atual vs " + classe.pctAlvo() + "% alvo)";
            return new SugestaoAporteDTO(classe.nome(), titulo, "TESOURO", valor, null, motivo);
        }

        String classeMercado = "FIIS".equals(classe.chave()) ? "FIIs" : "Ações / ETFs";
        AtivoMercadoDTO escolhido = radar.stream()
                .filter(a -> classeMercado.equals(a.classe()) && a.precoAtual() != null && a.precoAtual().compareTo(BigDecimal.ZERO) > 0)
                .max(Comparator.comparingInt(InvestimentosService::pontuarAtratividadeCompra)
                        .thenComparing(a -> a.margemBarsiPct() != null ? a.margemBarsiPct() : BigDecimal.valueOf(-999))
                        .thenComparing(a -> a.variacao52SemPct() != null ? a.variacao52SemPct().negate() : BigDecimal.ZERO))
                .orElse(null);

        if (escolhido == null) {
            return new SugestaoAporteDTO(
                    classe.nome(),
                    "Ativo da classe " + classe.nome(),
                    classe.chave(),
                    valor,
                    null,
                    "Classe abaixo da meta (" + classe.pctAtual() + "% atual vs " + classe.pctAlvo() + "% alvo)"
            );
        }

        int cotas = valor.divide(escolhido.precoAtual(), 0, RoundingMode.FLOOR).intValue();
        String barsiTxt = escolhido.precoTetoBarsi() != null
                ? " • Teto Barsi R$ " + formatBr(escolhido.precoTetoBarsi())
                        + (escolhido.margemBarsiPct() != null && escolhido.margemBarsiPct().compareTo(BigDecimal.ZERO) >= 0
                                ? " (+" + escolhido.margemBarsiPct() + "% margem)" : "")
                : "";
        String motivo = escolhido.sinal() + " (" + escolhido.variacao52SemPct() + "% da máx. 52s)"
                + barsiTxt + " • classe " + classe.pctAtual() + "% vs " + classe.pctAlvo() + "% alvo";
        return new SugestaoAporteDTO(
                classe.nome(),
                escolhido.ticker() + " (R$ " + escolhido.precoAtual() + ")",
                escolhido.ticker(),
                valor,
                cotas,
                motivo
        );
    }

    private List<String> gerarAlertas(
            PerfilRiscoInvestimento perfil,
            EstrategiaCarteira estrategia,
            BigDecimal gastoFixoMensal,
            BigDecimal reservaIdealCdb,
            BigDecimal saldoLiquidez,
            BigDecimal faltaReservaCdb,
            List<ClasseAlocacaoDTO> classes,
            IndicadoresMercadoDTO indicadores,
            List<AtivoMercadoDTO> radar
    ) {
        List<String> alertas = new ArrayList<>();
        alertas.add("Estratégia ativa (" + perfil.getTitulo() + "): " + perfil.getMetodoEstrategia() + ".");

        if (gastoFixoMensal.compareTo(BigDecimal.ZERO) == 0) {
            alertas.add("Marque suas contas essenciais como Fixa no Painel para calcularmos sua Reserva de Emergência em CDB automaticamente.");
        } else if (faltaReservaCdb.compareTo(BigDecimal.ZERO) > 0) {
            alertas.add("Reserva em CDB está em R$ " + formatBr(saldoLiquidez) + " de R$ " + formatBr(reservaIdealCdb)
                    + " (" + estrategia.getMesesReserva() + " meses de despesas fixas). Faltam R$ " + formatBr(faltaReservaCdb) + ".");
        } else {
            alertas.add("Reserva de Emergência em CDB atingida (" + estrategia.getMesesReserva() + " meses de custos fixos cobertos).");
        }

        if (indicadores.cdiAnual() != null && indicadores.cdiAnual().compareTo(new BigDecimal("10.0")) >= 0) {
            alertas.add("CDI em " + indicadores.cdiAnual() + "% a.a.: CDBs 100%+ CDI e Tesouro seguem com retorno real elevado.");
        }

        BigDecimal bandaNegativa = perfil.getBandaToleranciaPp().negate();
        for (ClasseAlocacaoDTO c : classes) {
            if (c.desvioPct().compareTo(bandaNegativa) <= 0) {
                alertas.add("Gatilho de rebalanceamento (" + perfil.getBandaToleranciaPp() + " p.p.): "
                        + c.nome() + " está " + c.desvioPct().abs() + " p.p. abaixo do objetivo (" + c.pctAtual() + "% vs " + c.pctAlvo() + "%).");
            }
        }

        radar.stream()
                .filter(a -> "COMPRA FORTE".equals(a.recomendacaoCompra()) || "BOM PARA COMPRAR".equals(a.recomendacaoCompra()))
                .limit(3)
                .forEach(a -> {
                    if (a.precoTetoBarsi() != null && a.margemBarsiPct() != null && a.margemBarsiPct().compareTo(BigDecimal.ZERO) >= 0) {
                        alertas.add("Barsi (Preço Teto): " + a.ticker() + " a R$ " + formatBr(a.precoAtual())
                                + " está " + a.margemBarsiPct() + "% abaixo do teto de R$ " + formatBr(a.precoTetoBarsi()) + " (DY >= 6%).");
                    } else if (a.variacao52SemPct() != null && a.variacao52SemPct().compareTo(new BigDecimal("-8.0")) <= 0) {
                        alertas.add("Buffett (Margem 52s): " + a.ticker() + " negocia " + a.variacao52SemPct().abs()
                                + "% abaixo da máxima de 52 semanas (R$ " + formatBr(a.precoAtual()) + ").");
                    }
                });

        return alertas;
    }

    private List<OportunidadeMercadoDTO> gerarOportunidadesEstruturadas(
            PerfilRiscoInvestimento perfil,
            BigDecimal pctReservaCdb,
            BigDecimal faltaReservaCdb,
            List<ClasseAlocacaoDTO> classes,
            IndicadoresMercadoDTO indicadores,
            List<AtivoMercadoDTO> radar
    ) {
        List<OportunidadeMercadoDTO> lista = new ArrayList<>();

        // Card 1: Reserva & Taxa CDI
        String cdiTxt = indicadores.cdiAnual() != null ? indicadores.cdiAnual() + "% a.a." : "patamar elevado";
        if (faltaReservaCdb.compareTo(new BigDecimal("20.00")) >= 0) {
            int pctAporteCdb = perfil.getFracaoPrioridadeReserva().multiply(CEM).intValue();
            lista.add(new OportunidadeMercadoDTO(
                    "1º Passo • Segurança",
                    "PRIORIDADE",
                    "CDB 100%+ CDI (" + pctAporteCdb + "% do aporte)",
                    "Técnica: Colchão de Liquidez",
                    "Sua reserva em CDB está em " + pctReservaCdb + "%. Com o CDI em " + cdiTxt + ", você protege seu caixa com liquidez diária antes de acelerar renda variável."
            ));
        } else {
            lista.add(new OportunidadeMercadoDTO(
                    "Reserva Completa",
                    "OK",
                    "Colchão de Segurança Atingido",
                    "Técnica: Reserva Formada",
                    "Sua reserva de " + perfil.getMesesReservaPadrao() + " meses em CDB está coberta. Os novos aportes podem focar 100% nas classes atrasadas da carteira."
            ));
        }

        // Card 2: Luiz Barsi — Preço Teto (DY >= 6%) & Setores Perenes BESST
        List<AtivoMercadoDTO> abaixoTetoBarsi = radar.stream()
                .filter(a -> ("FIIs".equals(a.classe()) || "Ações / ETFs".equals(a.classe()))
                        && a.margemBarsiPct() != null && a.margemBarsiPct().compareTo(BigDecimal.ZERO) >= 0)
                .sorted(Comparator.comparing(AtivoMercadoDTO::margemBarsiPct).reversed())
                .limit(2)
                .toList();

        if (!abaixoTetoBarsi.isEmpty()) {
            String nomesBarsi = abaixoTetoBarsi.stream()
                    .map(a -> a.ticker() + " (R$ " + formatBr(a.precoAtual()) + " vs Teto R$ " + formatBr(a.precoTetoBarsi()) + ", +" + a.margemBarsiPct() + "%)")
                    .collect(java.util.stream.Collectors.joining(" e "));
            lista.add(new OportunidadeMercadoDTO(
                    "Método Luiz Barsi • Preço Teto",
                    "OPORTUNIDADE",
                    "Abaixo do Preço Teto (DY >= 6% a.a.)",
                    "Técnica: Carteira Previdenciária & BESST",
                    nomesBarsi + " negociam com yield acima de 6% sobre a cotação atual — zona de acumulação para gerar renda vitalícia."
            ));
        }

        // Card 3: Warren Buffett — Margem de Segurança (Desconto vs Máxima 52s + Buy & Hold)
        ClasseAlocacaoDTO classeVariavelAtrasada = classes.stream()
                .filter(c -> ("FIIS".equals(c.chave()) || "ACOES".equals(c.chave())) && c.pctAlvo() > 0)
                .min(Comparator.comparing(ClasseAlocacaoDTO::desvioPct))
                .orElse(null);

        List<AtivoMercadoDTO> descontados = radar.stream()
                .filter(a -> ("FIIs".equals(a.classe()) || "Ações / ETFs".equals(a.classe()))
                        && a.variacao52SemPct() != null && a.variacao52SemPct().compareTo(new BigDecimal("-5.0")) <= 0)
                .sorted(Comparator.comparing(AtivoMercadoDTO::variacao52SemPct))
                .limit(2)
                .toList();

        if (!descontados.isEmpty()) {
            String nomes = descontados.stream()
                    .map(a -> a.ticker() + " (" + a.variacao52SemPct() + "% • R$ " + formatBr(a.precoAtual()) + ")")
                    .collect(java.util.stream.Collectors.joining(" e "));
            String focoClasse = (classeVariavelAtrasada != null && classeVariavelAtrasada.desvioPct().compareTo(BigDecimal.ZERO) < 0)
                    ? classeVariavelAtrasada.nome() + " está " + classeVariavelAtrasada.desvioPct().abs() + " p.p. abaixo da meta. "
                    : "";
            lista.add(new OportunidadeMercadoDTO(
                    "Warren Buffett • Value",
                    "OPORTUNIDADE",
                    "Margem de Segurança na B3",
                    "Técnica: Comprar Valor com Desconto (Sem Vender)",
                    focoClasse + nomes + " negociam com desconto relevante sobre a máxima de 52 semanas, melhorando seu preço médio no longo prazo."
            ));
        } else {
            ClasseAlocacaoDTO maisAtrasada = classes.stream()
                    .filter(c -> c.pctAlvo() > 0)
                    .min(Comparator.comparing(ClasseAlocacaoDTO::desvioPct))
                    .orElse(null);
            if (maisAtrasada != null) {
                lista.add(new OportunidadeMercadoDTO(
                        "Reequilíbrio • Bandas",
                        "BALANCEAR",
                        "Reforçar " + maisAtrasada.nome(),
                        "Técnica: Bandas de Rebalanceamento (±" + perfil.getBandaToleranciaPp() + " p.p.)",
                        "Mantenha os ativos acima do alvo sem vender (evita IR) e direcione o novo aporte para " + maisAtrasada.nome()
                                + " (" + maisAtrasada.pctAtual() + "% atual vs " + maisAtrasada.pctAlvo() + "% alvo)."
                ));
            }
        }

        // Card 4: Primo Rico (ARCA) & Cenário Macro Tesouro Direto
        AtivoMercadoDTO melhorTesouro = radar.stream()
                .filter(a -> "Tesouro Direto".equals(a.classe()))
                .max(Comparator.comparing(a -> a.dividendYield12m() != null ? a.dividendYield12m() : BigDecimal.ZERO))
                .orElse(null);
        String tesouroTitulo = melhorTesouro != null ? melhorTesouro.ticker() : "Tesouro IPCA+ / Selic";
        String tesouroDetalhe = melhorTesouro != null && melhorTesouro.dividendYield12m() != null
                ? "Hoje com taxa de " + melhorTesouro.dividendYield12m() + "% a.a."
                : "Proteção real contra inflação e juros altos.";
        lista.add(new OportunidadeMercadoDTO(
                "Primo Rico • ARCA & Macro",
                "MACRO",
                tesouroTitulo,
                "Técnica: 4 Pilares ARCA + Travamento de Juro Real",
                tesouroDetalhe + " Combine Renda Fixa soberana com FIIs, ações perenes e ETFs globais (ex.: IVVB11) rumo à Liberdade Financeira."
        ));

        return lista;
    }

    public static String classificarInvestimentoPluggy(InvestimentoPluggyDTO inv) {
        if (inv == null) {
            return "LIQUIDEZ";
        }
        String tipo = (inv.tipo() != null ? inv.tipo() : "").toUpperCase(Locale.ROOT);
        String subtipo = (inv.subtipo() != null ? inv.subtipo() : "").toUpperCase(Locale.ROOT);
        String nomeBruto = inv.nome() != null ? inv.nome() : "";
        String nome = Normalizer.normalize(nomeBruto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toUpperCase(Locale.ROOT);

        if ("TREASURY".equals(tipo) || subtipo.contains("TREASURY") || nome.contains("TESOURO")) {
            return "TESOURO";
        }
        if (tipo.contains("REAL_ESTATE") || subtipo.contains("REAL_ESTATE")
                || tipo.contains("FII") || subtipo.contains("FII") || subtipo.contains("REIT")
                || nome.contains("FII") || nome.contains("IMOBILIARI")
                || nome.contains("REAL ESTATE") || nome.contains("FIAGRO")) {
            return "FIIS";
        }
        Matcher matcherFii = TICKER_B3_11_PATTERN.matcher(nome);
        while (matcherFii.find()) {
            if (MercadoDadosService.ehTickerFii(matcherFii.group(1))) {
                return "FIIS";
            }
        }
        if ("STOCK".equals(tipo) || "EQUITY".equals(tipo) || "ETF".equals(tipo) || "BDR".equals(tipo)
                || subtipo.contains("STOCK") || subtipo.contains("ETF") || subtipo.contains("BDR")
                || TICKER_ACAO_PATTERN.matcher(nome).find()) {
            return "ACOES";
        }
        return "LIQUIDEZ";
    }

    private BigDecimal calcularRendaPassivaMensal(
            BigDecimal saldoLiquidez,
            BigDecimal saldoTesouro,
            BigDecimal saldoFiis,
            BigDecimal saldoAcoes,
            IndicadoresMercadoDTO indicadores,
            List<AtivoMercadoDTO> radar
    ) {
        double cdiAnual = indicadores.cdiAnual() != null && indicadores.cdiAnual().compareTo(BigDecimal.ZERO) > 0
                ? indicadores.cdiAnual().doubleValue()
                : 11.25;
        double selicAnual = indicadores.selicMetaAnual() != null && indicadores.selicMetaAnual().compareTo(BigDecimal.ZERO) > 0
                ? indicadores.selicMetaAnual().doubleValue()
                : cdiAnual;

        double taxaMensalCdbLiq = (Math.pow(1.0 + cdiAnual / 100.0, 1.0 / 12.0) - 1.0) * 0.85;
        double taxaMensalTesouroLiq = (Math.pow(1.0 + selicAnual / 100.0, 1.0 / 12.0) - 1.0) * 0.85;

        double dyFiisAnual = radar.stream()
                .filter(a -> "FIIs".equals(a.classe()) && a.dividendYield12m() != null && a.dividendYield12m().compareTo(BigDecimal.ZERO) > 0)
                .mapToDouble(a -> Math.min(20.0, a.dividendYield12m().doubleValue()))
                .average()
                .orElse(9.6);
        double dyAcoesAnual = radar.stream()
                .filter(a -> "Ações / ETFs".equals(a.classe()) && a.dividendYield12m() != null && a.dividendYield12m().compareTo(BigDecimal.ZERO) > 0)
                .mapToDouble(a -> Math.min(18.0, a.dividendYield12m().doubleValue()))
                .average()
                .orElse(6.0);

        double mensal = saldoLiquidez.doubleValue() * taxaMensalCdbLiq
                + saldoTesouro.doubleValue() * taxaMensalTesouroLiq
                + saldoFiis.doubleValue() * (dyFiisAnual / 100.0 / 12.0)
                + saldoAcoes.doubleValue() * (dyAcoesAnual / 100.0 / 12.0);

        return BigDecimal.valueOf(Math.max(0.0, mensal)).setScale(2, RoundingMode.HALF_UP);
    }

    private List<SugestaoVendaTrocaDTO> gerarSugestoesVendaTroca(
            List<InvestimentoPluggyDTO> ativosPluggy,
            List<ClasseAlocacaoDTO> classes,
            List<AtivoMercadoDTO> radarMercado,
            BigDecimal saldoTotalCarteira,
            BigDecimal faltaReservaCdb
    ) {
        if (ativosPluggy == null || ativosPluggy.isEmpty()) {
            return List.of();
        }

        Map<String, ClasseAlocacaoDTO> classePorChave = new HashMap<>();
        for (ClasseAlocacaoDTO c : classes) {
            classePorChave.put(c.chave(), c);
        }
        Map<String, AtivoMercadoDTO> radarPorTicker = new HashMap<>();
        for (AtivoMercadoDTO a : radarMercado) {
            if (a.ticker() != null) {
                radarPorTicker.put(a.ticker().toUpperCase(Locale.ROOT), a);
            }
        }

        DestinoTroca destino = resolverMelhorDestinoTroca(classes, radarMercado, faltaReservaCdb);
        List<SugestaoVendaTrocaDTO> analises = new ArrayList<>();

        for (InvestimentoPluggyDTO inv : ativosPluggy) {
            BigDecimal saldo = inv.saldo() != null ? inv.saldo() : BigDecimal.ZERO;
            if (saldo.compareTo(new BigDecimal("20.00")) < 0) {
                continue;
            }
            String chaveClasse = classificarInvestimentoPluggy(inv);
            ClasseAlocacaoDTO classeInfo = classePorChave.get(chaveClasse);
            if (classeInfo == null) {
                continue;
            }
            // Não sugere vender reserva de CDB ou Tesouro enquanto reserva não sobrar muito acima da meta
            if ("LIQUIDEZ".equals(chaveClasse) && faltaReservaCdb.compareTo(BigDecimal.ZERO) > 0) {
                continue;
            }
            if (("LIQUIDEZ".equals(chaveClasse) || "TESOURO".equals(chaveClasse))
                    && classeInfo.desvioPct().compareTo(new BigDecimal("15.0")) < 0) {
                continue;
            }

            String ticker = extrairTickerB3(inv.nome());
            AtivoMercadoDTO ativoRadar = ticker != null ? radarPorTicker.get(ticker) : null;
            BigDecimal desvio = classeInfo.desvioPct() != null ? classeInfo.desvioPct() : BigDecimal.ZERO;
            BigDecimal rendimento = inv.rendimento();

            int score = 30;
            if (desvio.compareTo(new BigDecimal("15.0")) >= 0) {
                score += 30;
            } else if (desvio.compareTo(new BigDecimal("8.0")) >= 0) {
                score += 15;
            } else if (desvio.compareTo(new BigDecimal("-5.0")) <= 0) {
                score -= 15;
            }

            boolean ativoEsticado = false;
            boolean ativoBarato = false;
            if (ativoRadar != null) {
                String rec = ativoRadar.recomendacaoCompra();
                boolean pertoTopo = ativoRadar.variacao52SemPct() != null
                        && ativoRadar.variacao52SemPct().compareTo(new BigDecimal("-2.5")) >= 0;
                boolean muitoAcimaTeto = ativoRadar.margemBarsiPct() != null
                        && ativoRadar.margemBarsiPct().compareTo(new BigDecimal("-25.0")) <= 0;

                if ("AGUARDAR".equals(rec) || (pertoTopo && ativoRadar.margemBarsiPct() != null && ativoRadar.margemBarsiPct().compareTo(BigDecimal.ZERO) < 0)) {
                    score += 25;
                    ativoEsticado = true;
                } else if ("COMPRA FORTE".equals(rec) || "BOM PARA COMPRAR".equals(rec)) {
                    score -= 25;
                    ativoBarato = true;
                }
                if (muitoAcimaTeto) {
                    score += 10;
                }
            }

            if (rendimento != null) {
                if (rendimento.compareTo(BigDecimal.ZERO) > 0) {
                    score += 15;
                } else if (rendimento.compareTo(BigDecimal.ZERO) < 0) {
                    score -= 20;
                }
            }

            if (destino.atrativo() && desvio.compareTo(new BigDecimal("8.0")) >= 0) {
                score += 10;
            }

            score = Math.max(0, Math.min(100, score));

            boolean semPrejuizo = rendimento == null || rendimento.compareTo(BigDecimal.ZERO) >= 0;
            boolean classeConcentrada = desvio.compareTo(new BigDecimal("5.0")) > 0;
            boolean ehEtf = ticker != null && "ARCA • ETF Global".equals(MercadoDadosService.resolverSetorBarsi(ticker, "Ações / ETFs"));

            String acao;
            String nivel;
            BigDecimal valorSugeridoTroca = null;
            String destinoTexto = null;
            StringBuilder exp = new StringBuilder();

            if (score >= 70 && classeConcentrada && semPrejuizo) {
                acao = "AVALIAR VENDA / TROCA";
                nivel = "VENDA_SUGERIDA";
                BigDecimal excedenteClasse = saldoTotalCarteira.multiply(desvio)
                        .divide(CEM, 2, RoundingMode.HALF_UP)
                        .max(BigDecimal.ZERO);
                valorSugeridoTroca = excedenteClasse.compareTo(BigDecimal.ZERO) > 0
                        ? saldo.min(excedenteClasse).min(LIMITE_ISENCAO_IR_ACOES)
                        : saldo.multiply(new BigDecimal("0.30")).setScale(2, RoundingMode.HALF_UP);
                destinoTexto = destino.rotulo();

                exp.append(classeInfo.nome()).append(" está ").append(desvio).append(" p.p. acima do seu alvo");
                if (ativoEsticado) {
                    exp.append(" e ").append(ticker).append(" está esticado perto da máxima/acima do Teto Barsi");
                }
                if (rendimento != null && rendimento.compareTo(BigDecimal.ZERO) > 0) {
                    exp.append(" (lucro acumulado R$ ").append(formatBr(rendimento)).append(")");
                }
                exp.append(". Vale avaliar realizar parte p/ aportar em ").append(destinoTexto).append(".");
            } else if (score >= 45) {
                acao = "MANTER (HOLD)";
                nivel = "HOLD";
                if (classeConcentrada) {
                    destinoTexto = destino.rotulo();
                    exp.append("Classe acima do alvo (+").append(desvio).append(" p.p.), mas sem motivo forte para vender agora. Pause novos aportes aqui e direcione dinheiro novo para ").append(destinoTexto).append(".");
                } else {
                    exp.append("Preço e peso em equilíbrio na carteira. Regra Buffett/Barsi: mantenha rendendo juros compostos sem girar à toa.");
                }
            } else {
                acao = "NÃO VENDER • BARATO";
                nivel = "OPORTUNIDADE";
                if (ativoBarato) {
                    exp.append(ticker != null ? ticker : inv.nome()).append(" está com desconto / abaixo do Preço Teto. Vender agora entregaria um bom pagador de renda barato.");
                } else if (rendimento != null && rendimento.compareTo(BigDecimal.ZERO) < 0) {
                    exp.append("Ativo com variação negativa temporária (R$ ").append(formatBr(rendimento)).append("). Sem perda de fundamento, não realize prejuízo na baixa — aproveite preços menores se estiver abaixo da meta.");
                } else {
                    exp.append("Classe ainda precisa crescer na sua estratégia (").append(classeInfo.pctAtual()).append("% atual vs ").append(classeInfo.pctAlvo()).append("% alvo).");
                }
            }

            String alertaIr = resolverAlertaIr(chaveClasse, ehEtf);
            String rotuloMetrica = "Calor de Venda " + score + "/100 • " + resolverDescricaoCalor(score);

            analises.add(new SugestaoVendaTrocaDTO(
                    inv.nome(),
                    classeInfo.nome(),
                    saldo.setScale(2, RoundingMode.HALF_UP),
                    acao,
                    nivel,
                    score,
                    rotuloMetrica,
                    destinoTexto,
                    valorSugeridoTroca,
                    alertaIr,
                    exp.toString()
            ));
        }

        return analises.stream()
                .sorted(Comparator.comparingInt(SugestaoVendaTrocaDTO::scoreVenda).reversed()
                        .thenComparing(SugestaoVendaTrocaDTO::saldoAtual, Comparator.reverseOrder()))
                .limit(6)
                .toList();
    }

    private DestinoTroca resolverMelhorDestinoTroca(
            List<ClasseAlocacaoDTO> classes,
            List<AtivoMercadoDTO> radarMercado,
            BigDecimal faltaReservaCdb
    ) {
        if (faltaReservaCdb.compareTo(new BigDecimal("100.00")) >= 0) {
            return new DestinoTroca("CDB Liquidez Diária (completar Reserva)", true);
        }
        ClasseAlocacaoDTO maisAtrasada = classes.stream()
                .filter(c -> c.desvioPct().compareTo(new BigDecimal("-3.0")) <= 0 && c.pctAlvo() > 0)
                .min(Comparator.comparing(ClasseAlocacaoDTO::desvioPct))
                .orElse(null);

        if (maisAtrasada == null) {
            AtivoMercadoDTO destaqueRadar = radarMercado.stream()
                    .max(Comparator.comparingInt(InvestimentosService::pontuarAtratividadeCompra))
                    .orElse(null);
            return destaqueRadar != null
                    ? new DestinoTroca(destaqueRadar.ticker() + " (" + destaqueRadar.classe() + ")", "COMPRA FORTE".equals(destaqueRadar.recomendacaoCompra()))
                    : new DestinoTroca("Classe mais atrasada da carteira", false);
        }

        if ("TESOURO".equals(maisAtrasada.chave())) {
            AtivoMercadoDTO tesouro = radarMercado.stream()
                    .filter(a -> "Tesouro Direto".equals(a.classe()))
                    .max(Comparator.comparing(a -> a.dividendYield12m() != null ? a.dividendYield12m() : BigDecimal.ZERO))
                    .orElse(null);
            return new DestinoTroca(tesouro != null ? tesouro.ticker() : "Tesouro IPCA+ / Selic", true);
        }
        if ("LIQUIDEZ".equals(maisAtrasada.chave())) {
            return new DestinoTroca("CDB 100%+ CDI", true);
        }

        String classeAlvo = "FIIS".equals(maisAtrasada.chave()) ? "FIIs" : "Ações / ETFs";
        AtivoMercadoDTO melhorAtivo = radarMercado.stream()
                .filter(a -> classeAlvo.equals(a.classe()))
                .max(Comparator.comparingInt(InvestimentosService::pontuarAtratividadeCompra))
                .orElse(null);
        if (melhorAtivo != null) {
            boolean bom = "COMPRA FORTE".equals(melhorAtivo.recomendacaoCompra()) || "BOM PARA COMPRAR".equals(melhorAtivo.recomendacaoCompra());
            return new DestinoTroca(melhorAtivo.ticker() + " (" + classeAlvo + ")", bom);
        }
        return new DestinoTroca(maisAtrasada.nome(), true);
    }

    private String resolverAlertaIr(String chaveClasse, boolean ehEtf) {
        if ("FIIS".equals(chaveClasse)) {
            return "IR FIIs: não há isenção de R$ 20 mil; qualquer lucro na venda paga 20% de DARF. Evite vender — reequilibre com novos aportes.";
        }
        if ("ACOES".equals(chaveClasse)) {
            if (ehEtf) {
                return "IR ETFs: não há isenção de R$ 20 mil; lucro na venda paga 15% de IR. Prefira balancear comprando outras classes.";
            }
            return "IR Ações BR: vendas até R$ 20.000/mês no total de ações têm isenção de IR sobre o lucro.";
        }
        return "Renda Fixa: resgate sofre IR regressivo sobre o rendimento (22,5% a 15% conforme prazo).";
    }

    private String resolverDescricaoCalor(int score) {
        if (score >= 70) return "Esticado e concentrado";
        if (score >= 45) return "Zona neutra (manter)";
        return "Barato / abaixo do alvo";
    }

    private String extrairTickerB3(String nome) {
        if (nome == null || nome.isBlank()) return null;
        String upper = nome.toUpperCase(Locale.ROOT);
        Matcher m = TICKER_ACAO_PATTERN.matcher(upper);
        return m.find() ? m.group(1) : null;
    }

    private record DestinoTroca(String rotulo, boolean atrativo) {}

    public static int pontuarAtratividadeCompra(AtivoMercadoDTO a) {
        if (a == null) return 0;
        int score = 0;
        if ("COMPRA FORTE".equals(a.recomendacaoCompra())) score += 4;
        else if ("BOM PARA COMPRAR".equals(a.recomendacaoCompra())) score += 2;
        if (a.margemBarsiPct() != null && a.margemBarsiPct().compareTo(BigDecimal.ZERO) >= 0) score += 2;
        if (a.setorBarsi() != null && a.setorBarsi().startsWith("BESST")) score += 1;
        return score;
    }

    private double resolverTaxaMensalLiberdadeFinanceira(IndicadoresMercadoDTO indicadores) {
        double cdiAnual = (indicadores != null && indicadores.cdiAnual() != null && indicadores.cdiAnual().compareTo(BigDecimal.ZERO) > 0)
                ? indicadores.cdiAnual().doubleValue()
                : 11.25;
        double taxaAnualConservadora = Math.max(7.5, Math.min(11.0, cdiAnual * 0.72));
        return Math.pow(1.0 + taxaAnualConservadora / 100.0, 1.0 / 12.0) - 1.0;
    }

    private int calcularMesesParaAlvo(double atual, double alvo, double aporteMensal, double taxaMensal) {
        if (atual >= alvo) return 0;
        if (aporteMensal <= 0 && taxaMensal <= 0) return 600;
        double saldo = atual;
        int meses = 0;
        while (saldo < alvo && meses < 600) {
            saldo = saldo * (1.0 + taxaMensal) + aporteMensal;
            meses++;
        }
        return meses;
    }

    private String formatBr(BigDecimal valor) {
        if (valor == null) return "0,00";
        return String.format(Locale.ROOT, "%.2f", valor).replace(".", ",");
    }

    protected YearMonth obterMesAnoAtual() {
        return YearMonth.now();
    }

    private Usuario exigirUsuarioPro() {
        Usuario usuario = AuthService.obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        if (!AuthService.isContaProEfetiva(usuario, pluggyAllowedEmail)) {
            throw new AccessDeniedException("Recurso exclusivo para contas PRO.");
        }
        return usuario;
    }
}

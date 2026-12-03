package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.dto.DespesaRequestDTO;
import com.marcosdev7.financas.dto.DespesaResponseDTO;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DespesaService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> CAMPOS_ORDENACAO_PERMITIDOS = Set.of(
            "dataVencimento", "valor", "descricao", "categoria", "isPaga", "mes", "ano", "id"
    );

    private final DespesaRepository despesaRepository;

    public Page<DespesaResponseDTO> listarDespesas(Pageable paginacao){
        return listarDespesas(paginacao, null, null);
    }

    public Page<DespesaResponseDTO> listarDespesas(Pageable paginacao, Mes mes, Integer ano) {
        Pageable paginacaoSegura = sanitizarPaginacao(paginacao);
        Usuario usuario = exigirUsuarioAutenticado();
        Page<Despesa> page;
        if (mes != null && ano != null) {
            page = despesaRepository.findByUsuarioIdAndMesAndAno(usuario.getId(), mes, ano, paginacaoSegura);
        } else if (mes != null) {
            page = despesaRepository.findByUsuarioIdAndMes(usuario.getId(), mes, paginacaoSegura);
        } else if (ano != null) {
            page = despesaRepository.findByUsuarioIdAndAno(usuario.getId(), ano, paginacaoSegura);
        } else {
            page = despesaRepository.findByUsuarioId(usuario.getId(), paginacaoSegura);
        }
        return page.map(this::paraDTO);
    }

    private Pageable sanitizarPaginacao(Pageable paginacao) {
        if (paginacao == null || paginacao.isUnpaged()) {
            return PageRequest.of(0, 10, Sort.by("dataVencimento"));
        }
        int page = Math.max(0, paginacao.getPageNumber());
        int size = Math.min(Math.max(1, paginacao.getPageSize()), MAX_PAGE_SIZE);

        List<Sort.Order> ordensValidas = paginacao.getSort().stream()
                .filter(order -> CAMPOS_ORDENACAO_PERMITIDOS.contains(order.getProperty()))
                .toList();

        Sort sortSeguro = ordensValidas.isEmpty()
                ? (paginacao.getSort().isUnsorted() ? Sort.unsorted() : Sort.by("dataVencimento"))
                : Sort.by(ordensValidas);

        return PageRequest.of(page, size, sortSeguro);
    }

    public Despesa encontrarDespesa(Long id){
        Usuario usuario = exigirUsuarioAutenticado();
        return despesaRepository.findByIdAndUsuarioId(id, usuario.getId()).orElseThrow();
    }

    @Transactional
    public DespesaResponseDTO cadastrarDespesas(DespesaRequestDTO despesaRequestDTO) {
        Usuario usuario = exigirUsuarioAutenticado();
        int anoBase = resolverAnoBase(despesaRequestDTO);
        int totalParcelas = despesaRequestDTO.totalParcelas() != null ? despesaRequestDTO.totalParcelas() : 1;

        if (totalParcelas > 1) {
            if (Boolean.TRUE.equals(despesaRequestDTO.isFixa())) {
                throw new IllegalArgumentException("Despesa fixa não pode ser parcelada. Escolha fixa ou parcelada.");
            }
            String grupo = UUID.randomUUID().toString();
            YearMonth baseYm = YearMonth.of(anoBase, despesaRequestDTO.mes().ordinal() + 1);
            List<Despesa> parcelas = new ArrayList<>(totalParcelas);

            for (int i = 1; i <= totalParcelas; i++) {
                YearMonth ymParcela = baseYm.plusMonths(i - 1L);
                Mes mesParcela = Mes.values()[ymParcela.getMonthValue() - 1];
                LocalDate vencimentoParcela = despesaRequestDTO.dataVencimento() != null
                        ? despesaRequestDTO.dataVencimento().plusMonths(i - 1L)
                        : null;

                Despesa parcela = new Despesa(
                        despesaRequestDTO.descricao(),
                        mesParcela,
                        ymParcela.getYear(),
                        despesaRequestDTO.valor(),
                        false,
                        vencimentoParcela,
                        despesaRequestDTO.categoria()
                );
                parcela.setUsuario(usuario);
                parcela.definirParcelamento(i, totalParcelas, grupo);
                parcelas.add(parcela);
            }

            List<Despesa> salvas = despesaRepository.saveAll(parcelas);
            return paraDTO(salvas.getFirst());
        }

        Despesa despesa = new Despesa(despesaRequestDTO.descricao(),
                despesaRequestDTO.mes(),
                anoBase,
                despesaRequestDTO.valor(),
                despesaRequestDTO.isFixa(),
                despesaRequestDTO.dataVencimento(),
                despesaRequestDTO.categoria());
        despesa.setUsuario(usuario);

        return paraDTO(despesaRepository.save(despesa));
    }

    private int resolverAnoBase(DespesaRequestDTO dto) {
        if (dto.ano() != null) {
            return dto.ano();
        }
        return dto.dataVencimento() != null
                ? dto.dataVencimento().getYear()
                : LocalDate.now().getYear();
    }

    @Transactional
    public DespesaResponseDTO atualizarDespesas(Long id, DespesaRequestDTO despesaRequestDTO) {
        var despesa = encontrarDespesa(id);
        despesa.atualizarInformacoes(despesaRequestDTO);
        return paraDTO(despesaRepository.save(despesa));
    }

    @Transactional
    public void deletarDespesas(Long id) {
        var despesa = encontrarDespesa(id);
        despesaRepository.delete(despesa);
    }

    @Transactional
    public void deletarDespesas(Long id, boolean apagarGrupo) {
        var despesa = encontrarDespesa(id);
        if (apagarGrupo && despesa.getGrupoParcelamento() != null && !despesa.getGrupoParcelamento().isBlank()) {
            despesaRepository.deleteByUsuarioIdAndGrupoParcelamento(
                    despesa.getUsuario().getId(),
                    despesa.getGrupoParcelamento()
            );
            return;
        }
        despesaRepository.delete(despesa);
    }

    @Transactional
    public DespesaResponseDTO pagarDespesa(Long id) {
        var despesa = encontrarDespesa(id);
        despesa.pagar();
        return paraDTO(despesaRepository.save(despesa));
    }

    @Transactional
    public DespesaResponseDTO estornarDespesa(Long id) {
        var despesa = encontrarDespesa(id);
        despesa.estornar();
        return paraDTO(despesaRepository.save(despesa));
    }

    public BigDecimal somarSaidaMes(Mes mes){
        return somarSaidaMes(mes, null);
    }

    public BigDecimal somarSaidaMes(Mes mes, Integer ano){
        Usuario usuario = exigirUsuarioAutenticado();
        var resumoDespesasMes = (ano == null)
                ? despesaRepository.findByMesAndUsuarioId(mes, usuario.getId())
                : despesaRepository.findByMesAndAnoAndUsuarioId(mes, ano, usuario.getId());

        return resumoDespesasMes.stream()
                .filter(d -> Boolean.TRUE.equals(d.getIsPaga()))
                .map(Despesa::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private DespesaResponseDTO paraDTO(Despesa despesa) {
        return new DespesaResponseDTO(
                despesa.getId(),
                despesa.getDescricao(),
                despesa.getValor(),
                despesa.getMes(),
                despesa.getDataVencimento(),
                despesa.getIsFixa(),
                despesa.getCategoria(),
                despesa.getIsPaga(),
                false,
                null,
                despesa.getAno(),
                despesa.getParcelaAtual(),
                despesa.getTotalParcelas(),
                despesa.getGrupoParcelamento()
        );
    }

    public BigDecimal somarTotalBruto(Mes mes) {
        return somarTotalBruto(mes, null);
    }

    public BigDecimal somarTotalBruto(Mes mes, Integer ano) {
        Usuario usuario = exigirUsuarioAutenticado();
        var resultado = (ano == null)
                ? despesaRepository.somarTotalPorMesEUsuario(mes, usuario.getId())
                : despesaRepository.somarTotalPorMesEAnoEUsuario(mes, ano, usuario.getId());

        return resultado == null ? BigDecimal.ZERO : resultado;
    }

    private static final int MAX_MESES_PREVIA = 12;
    private static final int MAX_MESES_PREVIA_SEM_ANO = 6;

    private record ItemPreviaFixa(
            String descricao,
            BigDecimal valor,
            LocalDate dataVencimento,
            String categoria,
            Mes mesOrigem
    ) {}

    public List<DespesaResponseDTO> listarPreviasMes(Mes mesAlvo) {
        return listarPreviasMes(mesAlvo, null);
    }

    public List<DespesaResponseDTO> listarPreviasMes(Mes mesAlvo, Integer anoAlvo) {
        Usuario usuario = exigirUsuarioAutenticado();
        if (mesAlvo == null) {
            return List.of();
        }

        Mes mesAtual = obterMesAtualCalendario();
        int anoAtual = LocalDate.now().getYear();
        boolean filtrarPorAno = anoAlvo != null;

        int distancia;
        if (filtrarPorAno) {
            long mesesEntre = ChronoUnit.MONTHS.between(
                    YearMonth.of(anoAtual, mesAtual.ordinal() + 1),
                    YearMonth.of(anoAlvo, mesAlvo.ordinal() + 1)
            );
            distancia = (int) mesesEntre;
        } else {
            distancia = (mesAlvo.ordinal() - mesAtual.ordinal() + 12) % 12;
        }

        int limite = filtrarPorAno ? MAX_MESES_PREVIA : MAX_MESES_PREVIA_SEM_ANO;
        if (distancia < 1 || distancia > limite) {
            return List.of();
        }

        Map<String, ItemPreviaFixa> fixasAtivas = new LinkedHashMap<>();
        List<Despesa> iniciais = buscarDespesasMesParaPrevia(mesAtual, filtrarPorAno ? anoAtual : null, usuario.getId());
        for (Despesa d : iniciais) {
            if (Boolean.TRUE.equals(d.getIsFixa())) {
                fixasAtivas.put(normalizarChaveDescricao(d.getDescricao()), new ItemPreviaFixa(
                        d.getDescricao(), d.getValor(), d.getDataVencimento(), d.getCategoria(), mesAtual
                ));
            }
        }

        YearMonth cursorYm = YearMonth.of(anoAtual, mesAtual.ordinal() + 1);
        for (int passo = 1; passo <= distancia; passo++) {
            cursorYm = cursorYm.plusMonths(1);
            Mes cursorMes = Mes.values()[cursorYm.getMonthValue() - 1];
            Integer cursorAno = filtrarPorAno ? cursorYm.getYear() : null;
            List<Despesa> reaisNoPasso = buscarDespesasMesParaPrevia(cursorMes, cursorAno, usuario.getId());

            Set<String> chavesReais = reaisNoPasso.stream()
                    .map(d -> normalizarChaveDescricao(d.getDescricao()))
                    .collect(Collectors.toSet());

            if (passo == distancia) {
                int anoFinal = cursorYm.getYear();
                return fixasAtivas.entrySet().stream()
                        .filter(e -> !chavesReais.contains(e.getKey()))
                        .map(e -> {
                            ItemPreviaFixa item = e.getValue();
                            return new DespesaResponseDTO(
                                    null,
                                    item.descricao(),
                                    item.valor(),
                                    cursorMes,
                                    item.dataVencimento() != null ? item.dataVencimento().plusMonths(1) : null,
                                    true,
                                    item.categoria(),
                                    false,
                                    true,
                                    item.mesOrigem(),
                                    anoFinal,
                                    null,
                                    null,
                                    null
                            );
                        })
                        .toList();
            }

            Map<String, ItemPreviaFixa> proximoEstado = new LinkedHashMap<>();
            for (Map.Entry<String, ItemPreviaFixa> entry : fixasAtivas.entrySet()) {
                ItemPreviaFixa item = entry.getValue();
                LocalDate proxData = item.dataVencimento() != null ? item.dataVencimento().plusMonths(1) : null;
                proximoEstado.put(entry.getKey(), new ItemPreviaFixa(
                        item.descricao(), item.valor(), proxData, item.categoria(), item.mesOrigem()
                ));
            }

            for (Despesa real : reaisNoPasso) {
                String chave = normalizarChaveDescricao(real.getDescricao());
                if (Boolean.TRUE.equals(real.getIsFixa())) {
                    proximoEstado.put(chave, new ItemPreviaFixa(
                            real.getDescricao(), real.getValor(), real.getDataVencimento(), real.getCategoria(), cursorMes
                    ));
                } else {
                    proximoEstado.remove(chave);
                }
            }
            fixasAtivas = proximoEstado;
        }

        return List.of();
    }

    private List<Despesa> buscarDespesasMesParaPrevia(Mes mes, Integer ano, Long usuarioId) {
        List<Despesa> resultado = (ano == null)
                ? despesaRepository.findByMesAndUsuarioId(mes, usuarioId)
                : despesaRepository.findByMesAndAnoAndUsuarioId(mes, ano, usuarioId);
        return Optional.ofNullable(resultado).orElse(List.of());
    }

    public BigDecimal somarPreviasFixasMes(Mes mes) {
        return somarPreviasFixasMes(mes, null);
    }

    public BigDecimal somarPreviasFixasMes(Mes mes, Integer ano) {
        return listarPreviasMes(mes, ano).stream()
                .map(DespesaResponseDTO::valor)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    protected Mes obterMesAtualCalendario() {
        return Mes.values()[LocalDate.now().getMonthValue() - 1];
    }

    private String normalizarChaveDescricao(String descricao) {
        return descricao == null ? "" : descricao.trim().toLowerCase(Locale.ROOT);
    }

    private Usuario exigirUsuarioAutenticado() {
        Usuario usuario = AuthService.obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        return usuario;
    }

}

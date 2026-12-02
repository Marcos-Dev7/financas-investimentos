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
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DespesaService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> CAMPOS_ORDENACAO_PERMITIDOS = Set.of(
            "dataVencimento", "valor", "descricao", "categoria", "isPaga", "mes", "id"
    );

    private final DespesaRepository despesaRepository;

    public Page<DespesaResponseDTO> listarDespesas(Pageable paginacao){
        Pageable paginacaoSegura = sanitizarPaginacao(paginacao);
        Usuario usuario = exigirUsuarioAutenticado();
        return despesaRepository.findByUsuarioId(usuario.getId(), paginacaoSegura)
                .map(this::paraDTO);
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
        Despesa despesa = new Despesa(despesaRequestDTO.descricao(),
                despesaRequestDTO.mes(),
                despesaRequestDTO.valor(),
                despesaRequestDTO.isFixa(),
                despesaRequestDTO.dataVencimento(),
                despesaRequestDTO.categoria());
        despesa.setUsuario(usuario);

        return paraDTO(despesaRepository.save(despesa));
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
        Usuario usuario = exigirUsuarioAutenticado();
        var resumoDespesasMes = despesaRepository.findByMesAndUsuarioId(mes, usuario.getId());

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
                despesa.getIsPaga()
        );
    }

    public BigDecimal somarTotalBruto(Mes mes) {
        Usuario usuario = exigirUsuarioAutenticado();
        var resultado = despesaRepository.somarTotalPorMesEUsuario(mes, usuario.getId());

        if (resultado == null){
            return BigDecimal.ZERO;
        } else {
            return resultado;
        }
    }

    private static final int MAX_MESES_PREVIA = 6;

    private record ItemPreviaFixa(
            String descricao,
            BigDecimal valor,
            LocalDate dataVencimento,
            String categoria,
            Mes mesOrigem
    ) {}

    public List<DespesaResponseDTO> listarPreviasMes(Mes mesAlvo) {
        Usuario usuario = exigirUsuarioAutenticado();
        if (mesAlvo == null) {
            return List.of();
        }

        Mes mesAtual = obterMesAtualCalendario();
        int distancia = (mesAlvo.ordinal() - mesAtual.ordinal() + 12) % 12;
        if (distancia < 1 || distancia > MAX_MESES_PREVIA) {
            return List.of();
        }

        Map<String, ItemPreviaFixa> fixasAtivas = new LinkedHashMap<>();
        List<Despesa> iniciais = Optional.ofNullable(
                despesaRepository.findByMesAndUsuarioId(mesAtual, usuario.getId())
        ).orElse(List.of());
        for (Despesa d : iniciais) {
            if (Boolean.TRUE.equals(d.getIsFixa())) {
                fixasAtivas.put(normalizarChaveDescricao(d.getDescricao()), new ItemPreviaFixa(
                        d.getDescricao(), d.getValor(), d.getDataVencimento(), d.getCategoria(), mesAtual
                ));
            }
        }

        Mes cursor = mesAtual;
        for (int passo = 1; passo <= distancia; passo++) {
            cursor = cursor.proximo();
            List<Despesa> reaisNoPasso = Optional.ofNullable(
                    despesaRepository.findByMesAndUsuarioId(cursor, usuario.getId())
            ).orElse(List.of());

            Set<String> chavesReais = reaisNoPasso.stream()
                    .map(d -> normalizarChaveDescricao(d.getDescricao()))
                    .collect(Collectors.toSet());

            if (passo == distancia) {
                Mes mesFinal = cursor;
                return fixasAtivas.entrySet().stream()
                        .filter(e -> !chavesReais.contains(e.getKey()))
                        .map(e -> {
                            ItemPreviaFixa item = e.getValue();
                            return new DespesaResponseDTO(
                                    null,
                                    item.descricao(),
                                    item.valor(),
                                    mesFinal,
                                    item.dataVencimento() != null ? item.dataVencimento().plusMonths(1) : null,
                                    true,
                                    item.categoria(),
                                    false,
                                    true,
                                    item.mesOrigem()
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
                            real.getDescricao(), real.getValor(), real.getDataVencimento(), real.getCategoria(), cursor
                    ));
                } else {
                    proximoEstado.remove(chave);
                }
            }
            fixasAtivas = proximoEstado;
        }

        return List.of();
    }

    public BigDecimal somarPreviasFixasMes(Mes mes) {
        return listarPreviasMes(mes).stream()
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

package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.dto.SaldoRequestDTO;
import com.marcosdev7.financas.dto.SaldoResponseDTO;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import lombok.RequiredArgsConstructor;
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
public class SaldoService {

    private static final int MAX_MESES_PREVIA = 12;
    private final SaldoRepository saldoRepository;

    @Transactional
    public Saldo cadastrarSaldo(SaldoRequestDTO saldoRequestDTO){
        Usuario usuario = exigirUsuarioAutenticado();
        int totalParcelas = saldoRequestDTO.totalParcelas() != null ? saldoRequestDTO.totalParcelas() : 1;

        if (totalParcelas > 1) {
            if (Boolean.TRUE.equals(saldoRequestDTO.isFixa())) {
                throw new IllegalArgumentException("Receita fixa não pode ser parcelada. Escolha fixa ou parcelada.");
            }
            boolean recebidaInicial = Boolean.TRUE.equals(saldoRequestDTO.isRecebida());
            String grupo = UUID.randomUUID().toString();
            YearMonth baseYm = YearMonth.of(saldoRequestDTO.ano(), saldoRequestDTO.mes().ordinal() + 1);
            List<Saldo> parcelas = new ArrayList<>(totalParcelas);

            for (int i = 1; i <= totalParcelas; i++) {
                YearMonth ym = baseYm.plusMonths(i - 1L);
                Mes mesParcela = Mes.values()[ym.getMonthValue() - 1];
                Saldo parcela = new Saldo(
                        saldoRequestDTO.descricao(),
                        saldoRequestDTO.valor(),
                        mesParcela,
                        ym.getYear(),
                        false,
                        recebidaInicial
                );
                parcela.setUsuario(usuario);
                parcela.definirParcelamento(i, totalParcelas, grupo);
                parcelas.add(parcela);
            }
            return saldoRepository.saveAll(parcelas).getFirst();
        }

        boolean isFixa = Boolean.TRUE.equals(saldoRequestDTO.isFixa());
        boolean isRecebida = saldoRequestDTO.isRecebida() == null || Boolean.TRUE.equals(saldoRequestDTO.isRecebida());
        Saldo saldo = new Saldo(
                saldoRequestDTO.descricao(),
                saldoRequestDTO.valor(),
                saldoRequestDTO.mes(),
                saldoRequestDTO.ano(),
                isFixa,
                isRecebida
        );
        saldo.setUsuario(usuario);

        return saldoRepository.save(saldo);
    }

    public BigDecimal somarTotalEntradas(Mes mes){
        Usuario usuario = exigirUsuarioAutenticado();
        var resumoSaldoMes = saldoRepository.findByMesAndUsuarioId(mes, usuario.getId());

        return resumoSaldoMes.stream()
                .map(Saldo::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal somarTotalEntradas(Mes mes, Integer ano) {
        if (ano == null) {
            return somarTotalEntradas(mes);
        }
        Usuario usuario = exigirUsuarioAutenticado();
        return Optional.ofNullable(saldoRepository.findByMesAndAnoAndUsuarioId(mes, ano, usuario.getId()))
                .orElse(List.of())
                .stream()
                .map(Saldo::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal somarEntradasRecebidas(Mes mes, Integer ano) {
        Usuario usuario = exigirUsuarioAutenticado();
        List<Saldo> lista = (ano == null)
                ? saldoRepository.findByMesAndUsuarioId(mes, usuario.getId())
                : saldoRepository.findByMesAndAnoAndUsuarioId(mes, ano, usuario.getId());
        return Optional.ofNullable(lista).orElse(List.of()).stream()
                .filter(s -> !Boolean.FALSE.equals(s.getIsRecebida()))
                .map(Saldo::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public List<SaldoResponseDTO> listarSaldos() {
        Usuario usuario = exigirUsuarioAutenticado();
        var saldos = saldoRepository.findByUsuarioId(usuario.getId());

        return saldos.stream()
                .map(this::paraDTO)
                .toList();
    }

    public List<SaldoResponseDTO> listarPreviasReceitasMes(Mes mesAlvo, Integer anoAlvo) {
        Usuario usuario = exigirUsuarioAutenticado();
        if (mesAlvo == null || anoAlvo == null) {
            return List.of();
        }
        YearMonth ymAtual = obterMesAnoAtual();
        YearMonth ymAlvo = YearMonth.of(anoAlvo, mesAlvo.ordinal() + 1);
        long distancia = ChronoUnit.MONTHS.between(ymAtual, ymAlvo);
        if (distancia < 1 || distancia > MAX_MESES_PREVIA) {
            return List.of();
        }

        Mes mesAtual = Mes.values()[ymAtual.getMonthValue() - 1];
        Map<String, Saldo> fixasAtivas = new LinkedHashMap<>();
        List<Saldo> iniciais = Optional.ofNullable(
                saldoRepository.findByMesAndAnoAndUsuarioId(mesAtual, ymAtual.getYear(), usuario.getId())
        ).orElse(List.of());
        for (Saldo s : iniciais) {
            if (Boolean.TRUE.equals(s.getIsFixa())) {
                fixasAtivas.put(normalizarChave(s.getDescricao()), s);
            }
        }

        YearMonth cursor = ymAtual;
        for (int passo = 1; passo <= distancia; passo++) {
            cursor = cursor.plusMonths(1);
            Mes cursorMes = Mes.values()[cursor.getMonthValue() - 1];
            List<Saldo> reaisNoPasso = Optional.ofNullable(
                    saldoRepository.findByMesAndAnoAndUsuarioId(cursorMes, cursor.getYear(), usuario.getId())
            ).orElse(List.of());

            Set<String> chavesReais = reaisNoPasso.stream()
                    .map(s -> normalizarChave(s.getDescricao()))
                    .collect(Collectors.toSet());

            if (passo == distancia) {
                int anoFinal = cursor.getYear();
                return fixasAtivas.entrySet().stream()
                        .filter(e -> !chavesReais.contains(e.getKey()))
                        .map(e -> new SaldoResponseDTO(
                                null,
                                e.getValue().getDescricao(),
                                e.getValue().getValor(),
                                cursorMes,
                                anoFinal,
                                true,
                                false,
                                null,
                                null,
                                null
                        ))
                        .toList();
            }

            Map<String, Saldo> proximo = new LinkedHashMap<>(fixasAtivas);
            for (Saldo real : reaisNoPasso) {
                String chave = normalizarChave(real.getDescricao());
                if (Boolean.TRUE.equals(real.getIsFixa())) {
                    proximo.put(chave, real);
                } else {
                    proximo.remove(chave);
                }
            }
            fixasAtivas = proximo;
        }
        return List.of();
    }

    public BigDecimal somarPreviaReceitasFixasMes(Mes mes, Integer ano) {
        return listarPreviasReceitasMes(mes, ano).stream()
                .map(SaldoResponseDTO::valor)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    protected YearMonth obterMesAnoAtual() {
        return YearMonth.now();
    }

    private String normalizarChave(String descricao) {
        return descricao == null ? "" : descricao.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public void deletarSaldos(Long id) {
        var saldo = encontrarSaldo(id);
        saldoRepository.delete(saldo);
    }

    @Transactional
    public void deletarSaldos(Long id, boolean apagarGrupo) {
        var saldo = encontrarSaldo(id);
        if (apagarGrupo && saldo.getGrupoParcelamento() != null && !saldo.getGrupoParcelamento().isBlank()) {
            saldoRepository.deleteByUsuarioIdAndGrupoParcelamento(
                    saldo.getUsuario().getId(),
                    saldo.getGrupoParcelamento()
            );
            return;
        }
        saldoRepository.delete(saldo);
    }

    @Transactional
    public SaldoResponseDTO atualizarSaldos(Long id, SaldoRequestDTO saldoRequestDTO) {
        var saldo = encontrarSaldo(id);
        saldo.atualizarInformacoes(saldoRequestDTO);

        int novasParcelas = saldoRequestDTO.totalParcelas() != null ? saldoRequestDTO.totalParcelas() : 1;
        boolean podeParcelarExistente = (saldo.getTotalParcelas() == null || saldo.getTotalParcelas() <= 1)
                && (saldo.getGrupoParcelamento() == null || saldo.getGrupoParcelamento().isBlank());

        if (novasParcelas > 1) {
            if (Boolean.TRUE.equals(saldo.getIsFixa())) {
                throw new IllegalArgumentException("Receita fixa não pode ser parcelada. Escolha fixa ou parcelada.");
            }
            if (!podeParcelarExistente) {
                throw new IllegalArgumentException("Esta receita já faz parte de um parcelamento.");
            }

            String grupo = UUID.randomUUID().toString();
            saldo.definirParcelamento(1, novasParcelas, grupo);
            Saldo primeiraSalva = saldoRepository.save(saldo);

            YearMonth baseYm = YearMonth.of(primeiraSalva.getAno(), primeiraSalva.getMes().ordinal() + 1);
            List<Saldo> futuras = new ArrayList<>(novasParcelas - 1);
            for (int i = 2; i <= novasParcelas; i++) {
                YearMonth ym = baseYm.plusMonths(i - 1L);
                Mes mesParcela = Mes.values()[ym.getMonthValue() - 1];
                Saldo parcela = new Saldo(
                        primeiraSalva.getDescricao(),
                        primeiraSalva.getValor(),
                        mesParcela,
                        ym.getYear(),
                        false,
                        false
                );
                parcela.setUsuario(primeiraSalva.getUsuario());
                parcela.definirParcelamento(i, novasParcelas, grupo);
                futuras.add(parcela);
            }
            saldoRepository.saveAll(futuras);
            return paraDTO(primeiraSalva);
        }

        return paraDTO(saldoRepository.save(saldo));
    }

    @Transactional
    public SaldoResponseDTO marcarComoRecebido(Long id) {
        var saldo = encontrarSaldo(id);
        saldo.marcarRecebida();
        return paraDTO(saldoRepository.save(saldo));
    }

    @Transactional
    public SaldoResponseDTO estornarRecebimento(Long id) {
        var saldo = encontrarSaldo(id);
        saldo.estornarRecebimento();
        return paraDTO(saldoRepository.save(saldo));
    }

    private Saldo encontrarSaldo(Long id) {
        Usuario usuario = exigirUsuarioAutenticado();
        return saldoRepository.findByIdAndUsuarioId(id, usuario.getId()).orElseThrow();
    }

    private Usuario exigirUsuarioAutenticado() {
        Usuario usuario = AuthService.obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        return usuario;
    }

    private SaldoResponseDTO paraDTO(Saldo saldo){
        return new SaldoResponseDTO(
                saldo.getId(),
                saldo.getDescricao(),
                saldo.getValor(),
                saldo.getMes(),
                saldo.getAno(),
                Boolean.TRUE.equals(saldo.getIsFixa()),
                !Boolean.FALSE.equals(saldo.getIsRecebida()),
                saldo.getParcelaAtual(),
                saldo.getTotalParcelas(),
                saldo.getGrupoParcelamento()
        );
    }
}

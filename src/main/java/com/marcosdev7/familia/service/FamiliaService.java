package com.marcosdev7.familia.service;

import com.marcosdev7.familia.domain.MembroFamilia;
import com.marcosdev7.familia.domain.StatusFamilia;
import com.marcosdev7.familia.dto.*;
import com.marcosdev7.familia.repository.MembroFamiliaRepository;
import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.domain.Status;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.service.AuthService;
import com.marcosdev7.usuarios.service.EmailService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class FamiliaService {

    private static final int HORAS_VALIDADE_CONVITE = 48;

    private final MembroFamiliaRepository membroFamiliaRepository;
    private final DespesaRepository despesaRepository;
    private final SaldoRepository saldoRepository;
    private final EmailService emailService;

    @Transactional
    public MembroFamiliaItemDTO enviarConvite(ConviteFamiliaRequestDTO dto) {
        Usuario titular = exigirUsuarioAutenticado();
        String emailConvidado = dto.emailConvidado().trim().toLowerCase();

        if (emailConvidado.equalsIgnoreCase(titular.getEmail())) {
            throw new IllegalArgumentException("Você não pode enviar um convite para o seu próprio e-mail");
        }

        List<MembroFamilia> vinculosComoMembro = membroFamiliaRepository
                .findByMembroIdAndStatus(titular.getId(), StatusFamilia.ACEITO);
        if (!vinculosComoMembro.isEmpty()) {
            throw new IllegalArgumentException("Você já participa de uma família como membro convidado");
        }

        List<MembroFamilia> existentesDoTitular = membroFamiliaRepository
                .findByTitularIdOrderByDataCriacaoDesc(titular.getId());

        Optional<MembroFamilia> conviteExistente = existentesDoTitular.stream()
                .filter(m -> m.getEmailConvidado().equalsIgnoreCase(emailConvidado))
                .findFirst();

        String novoToken = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime novaExpiracao = LocalDateTime.now().plusHours(HORAS_VALIDADE_CONVITE);

        if (conviteExistente.isPresent()) {
            MembroFamilia vinculo = conviteExistente.get();
            if (vinculo.getStatus() == StatusFamilia.ACEITO) {
                throw new IllegalArgumentException("Este usuário já faz parte da sua família");
            }
            membroFamiliaRepository.delete(vinculo);
            membroFamiliaRepository.flush();
        }

        boolean titularCompartilha = existentesDoTitular.isEmpty()
                || Boolean.TRUE.equals(existentesDoTitular.getFirst().getTitularCompartilhaRenda());
        boolean titularCompartilhaDespesas = existentesDoTitular.isEmpty()
                || Boolean.TRUE.equals(existentesDoTitular.getFirst().getTitularCompartilhaDespesas());

        MembroFamilia novoConvite = new MembroFamilia(
                titular,
                emailConvidado,
                novoToken,
                novaExpiracao,
                titularCompartilha,
                titularCompartilhaDespesas
        );

        MembroFamilia salvo = membroFamiliaRepository.save(novoConvite);
        emailService.enviarConviteFamilia(emailConvidado, titular.getNome(), novoToken);

        return paraItemDTO(salvo, true);
    }

    @Transactional
    public PainelFamiliaResponseDTO aceitarConvite(AceitarConviteDTO dto) {
        Usuario usuarioLogado = exigirUsuarioAutenticado();
        if (!Boolean.TRUE.equals(usuarioLogado.getEmailVerificado())) {
            throw new AccessDeniedException("Verifique seu e-mail antes de aceitar um convite familiar");
        }
        String tokenLimpo = dto.token().trim();

        MembroFamilia convite = membroFamiliaRepository.findByTokenConvite(tokenLimpo)
                .orElseThrow(() -> new IllegalArgumentException("Convite inválido ou não encontrado"));

        if (convite.getStatus() == StatusFamilia.ACEITO) {
            throw new IllegalArgumentException("Este convite já foi aceito anteriormente");
        }

        if (LocalDateTime.now().isAfter(convite.getDataExpiracao())) {
            throw new IllegalArgumentException("Este convite expirou (prazo de 48h). Peça um novo convite ao titular.");
        }

        if (!convite.getEmailConvidado().equalsIgnoreCase(usuarioLogado.getEmail())) {
            throw new AccessDeniedException("Este convite foi enviado exclusivamente para o e-mail " + convite.getEmailConvidado());
        }

        if (convite.getTitular().getId().equals(usuarioLogado.getId())) {
            throw new IllegalArgumentException("O próprio titular não pode aceitar o convite");
        }

        boolean jaEMembroAtivo = !membroFamiliaRepository
                .findByMembroIdAndStatus(usuarioLogado.getId(), StatusFamilia.ACEITO)
                .isEmpty();
        boolean jaETitularAtivo = membroFamiliaRepository
                .findByTitularIdOrderByDataCriacaoDesc(usuarioLogado.getId())
                .stream()
                .anyMatch(v -> v.getStatus() == StatusFamilia.ACEITO);

        if (jaEMembroAtivo || jaETitularAtivo) {
            throw new IllegalArgumentException("Você já participa de uma família ativa. Encerre seu vínculo atual antes de aceitar outro convite.");
        }

        convite.aceitar(usuarioLogado);
        membroFamiliaRepository.save(convite);

        return obterPainelFamilia();
    }

    @Transactional
    public PainelFamiliaResponseDTO alterarCompartilhamentoRenda(CompartilharRendaDTO dto) {
        Usuario usuario = exigirUsuarioAutenticado();
        boolean compartilhar = Boolean.TRUE.equals(dto.compartilhar());

        List<MembroFamilia> comoTitular = membroFamiliaRepository.findByTitularIdOrderByDataCriacaoDesc(usuario.getId());
        if (!comoTitular.isEmpty()) {
            comoTitular.forEach(v -> v.alterarCompartilhamentoTitular(compartilhar));
            membroFamiliaRepository.saveAll(comoTitular);
            return obterPainelFamilia();
        }

        List<MembroFamilia> comoMembro = membroFamiliaRepository.findByMembroIdAndStatus(usuario.getId(), StatusFamilia.ACEITO);
        if (!comoMembro.isEmpty()) {
            comoMembro.forEach(v -> v.alterarCompartilhamentoMembro(compartilhar));
            membroFamiliaRepository.saveAll(comoMembro);
            return obterPainelFamilia();
        }

        throw new AccessDeniedException("Você ainda não participa de uma família ativa");
    }

    @Transactional
    public PainelFamiliaResponseDTO alterarCompartilhamentoDespesas(CompartilharDespesasDTO dto) {
        Usuario usuario = exigirUsuarioAutenticado();
        boolean compartilhar = Boolean.TRUE.equals(dto.compartilhar());

        List<MembroFamilia> comoTitular = membroFamiliaRepository.findByTitularIdOrderByDataCriacaoDesc(usuario.getId());
        if (!comoTitular.isEmpty()) {
            comoTitular.forEach(v -> v.alterarCompartilhamentoDespesasTitular(compartilhar));
            membroFamiliaRepository.saveAll(comoTitular);
            return obterPainelFamilia();
        }

        List<MembroFamilia> comoMembro = membroFamiliaRepository.findByMembroIdAndStatus(usuario.getId(), StatusFamilia.ACEITO);
        if (!comoMembro.isEmpty()) {
            comoMembro.forEach(v -> v.alterarCompartilhamentoDespesasMembro(compartilhar));
            membroFamiliaRepository.saveAll(comoMembro);
            return obterPainelFamilia();
        }

        throw new AccessDeniedException("Você ainda não participa de uma família ativa");
    }

    @Transactional
    public void removerMembroOuConvite(Long vinculoId) {
        Usuario usuario = exigirUsuarioAutenticado();
        MembroFamilia vinculo = membroFamiliaRepository.findById(vinculoId)
                .orElseThrow(() -> new NoSuchElementException("Vínculo familiar não encontrado"));

        boolean souTitular = vinculo.getTitular().getId().equals(usuario.getId());
        boolean souOProprioMembro = vinculo.getMembro() != null && vinculo.getMembro().getId().equals(usuario.getId());

        if (!souTitular && !souOProprioMembro) {
            throw new AccessDeniedException("Apenas o titular da família pode remover membros");
        }

        membroFamiliaRepository.delete(vinculo);
    }

    public PainelFamiliaResponseDTO obterPainelFamilia() {
        Usuario usuario = exigirUsuarioAutenticado();

        List<MembroFamiliaItemDTO> convitesPendentesParaMim = membroFamiliaRepository
                .findByEmailConvidadoIgnoreCaseAndStatus(usuario.getEmail(), StatusFamilia.PENDENTE)
                .stream()
                .filter(c -> LocalDateTime.now().isBefore(c.getDataExpiracao()))
                .map(c -> new MembroFamiliaItemDTO(
                        c.getId(),
                        c.getTitular().getNome(),
                        c.getTitular().getEmail(),
                        c.getStatus(),
                        c.getTitularCompartilhaRenda(),
                        c.getTokenConvite(),
                        c.getDataExpiracao(),
                        true
                ))
                .toList();

        // Caso 1: Usuário é membro aceito na família de outro titular
        List<MembroFamilia> vinculosComoMembro = membroFamiliaRepository
                .findByMembroIdAndStatus(usuario.getId(), StatusFamilia.ACEITO);

        if (!vinculosComoMembro.isEmpty()) {
            MembroFamilia meuVinculo = vinculosComoMembro.getFirst();
            Usuario titular = meuVinculo.getTitular();
            List<MembroFamilia> todosDaFamilia = membroFamiliaRepository
                    .findByTitularIdOrderByDataCriacaoDesc(titular.getId())
                    .stream()
                    .filter(v -> v.getStatus() == StatusFamilia.ACEITO)
                    .toList();

            List<MembroFamiliaItemDTO> itens = new ArrayList<>();
            itens.add(new MembroFamiliaItemDTO(
                    meuVinculo.getId(),
                    titular.getNome() + " (Gestor)",
                    titular.getEmail(),
                    StatusFamilia.ACEITO,
                    meuVinculo.getTitularCompartilhaRenda(),
                    meuVinculo.getTitularCompartilhaDespesas(),
                    null,
                    null,
                    true
            ));

            todosDaFamilia.forEach(v -> itens.add(paraItemDTO(v, false)));

            return new PainelFamiliaResponseDTO(
                    true,
                    false,
                    titular.getNome(),
                    titular.getEmail(),
                    meuVinculo.getMembroCompartilhaRenda(),
                    meuVinculo.getMembroCompartilhaDespesas(),
                    itens,
                    convitesPendentesParaMim
            );
        }

        // Caso 2: Usuário é titular (ou ainda não criou vínculos)
        List<MembroFamilia> vinculosDoTitular = membroFamiliaRepository
                .findByTitularIdOrderByDataCriacaoDesc(usuario.getId());

        boolean possuiMembroAceito = vinculosDoTitular.stream()
                .anyMatch(v -> v.getStatus() == StatusFamilia.ACEITO);

        boolean minhaRendaCompartilhada = vinculosDoTitular.isEmpty()
                || Boolean.TRUE.equals(vinculosDoTitular.getFirst().getTitularCompartilhaRenda());

        boolean minhasDespesasCompartilhadas = vinculosDoTitular.isEmpty()
                || Boolean.TRUE.equals(vinculosDoTitular.getFirst().getTitularCompartilhaDespesas());

        List<MembroFamiliaItemDTO> listaMembros = vinculosDoTitular.stream()
                .map(v -> paraItemDTO(v, true))
                .toList();

        return new PainelFamiliaResponseDTO(
                possuiMembroAceito,
                true,
                usuario.getNome(),
                usuario.getEmail(),
                minhaRendaCompartilhada,
                minhasDespesasCompartilhadas,
                listaMembros,
                convitesPendentesParaMim
        );
    }

    public List<DespesaFamiliaResponseDTO> listarDespesasFamilia(Mes mes) {
        return listarDespesasFamilia(mes, null);
    }

    public List<DespesaFamiliaResponseDTO> listarDespesasFamilia(Mes mes, Integer ano) {
        Usuario usuario = exigirUsuarioAutenticado();
        ContextoFamiliaAtiva contexto = exigirContextoFamiliaAtiva(usuario);

        if (contexto.usuariosComDespesasCompartilhadasIds().isEmpty()) {
            return List.of();
        }

        List<Despesa> despesas;
        if (mes != null && ano != null) {
            despesas = despesaRepository.findByMesAndAnoAndUsuarioIdIn(mes, ano, contexto.usuariosComDespesasCompartilhadasIds());
        } else if (mes != null) {
            despesas = despesaRepository.findByMesAndUsuarioIdIn(mes, contexto.usuariosComDespesasCompartilhadasIds());
        } else {
            despesas = despesaRepository.findByUsuarioIdInOrderByDataVencimentoAsc(contexto.usuariosComDespesasCompartilhadasIds());
            if (ano != null) {
                despesas = despesas.stream().filter(d -> ano.equals(d.getAno())).toList();
            }
        }

        return despesas.stream()
                .sorted(Comparator.comparing(
                        Despesa::getDataVencimento,
                        Comparator.nullsLast(Comparator.naturalOrder())
                ))
                .map(d -> paraDespesaFamiliaDTO(d, usuario, false))
                .toList();
    }

    public List<DespesaFamiliaResponseDTO> listarPreviasFamilia(Mes mes) {
        return listarPreviasFamilia(mes, null);
    }

    public List<DespesaFamiliaResponseDTO> listarPreviasFamilia(Mes mes, Integer ano) {
        Usuario usuario = exigirUsuarioAutenticado();
        ContextoFamiliaAtiva contexto = exigirContextoFamiliaAtiva(usuario);
        return montarPreviasFamilia(mes, ano, contexto, usuario);
    }

    private static final int MAX_MESES_PREVIA = 12;
    private static final int MAX_MESES_PREVIA_SEM_ANO = 6;

    private record ItemPreviaFamilia(
            String descricao,
            BigDecimal valor,
            LocalDate dataVencimento,
            String categoria,
            String responsavelNome,
            boolean pertenceAoUsuarioLogado,
            Mes mesOrigem
    ) {}

    private int calcularDistanciaPrevia(Mes mesAlvo, Integer anoAlvo) {
        if (mesAlvo == null) {
            return -1;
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
        return (distancia >= 1 && distancia <= limite) ? distancia : -1;
    }

    private List<DespesaFamiliaResponseDTO> montarPreviasFamilia(Mes mesAlvo, Integer anoAlvo, ContextoFamiliaAtiva contexto, Usuario usuarioLogado) {
        if (mesAlvo == null || contexto.usuariosComDespesasCompartilhadasIds().isEmpty()) {
            return List.of();
        }

        Mes mesAtual = obterMesAtualCalendario();
        int anoAtual = LocalDate.now().getYear();
        boolean filtrarPorAno = anoAlvo != null;
        int distancia = calcularDistanciaPrevia(mesAlvo, anoAlvo);
        if (distancia < 1) {
            return List.of();
        }

        Map<String, ItemPreviaFamilia> fixasAtivas = new LinkedHashMap<>();
        List<Despesa> iniciais = buscarDespesasFamiliaParaPrevia(mesAtual, filtrarPorAno ? anoAtual : null, contexto.usuariosComDespesasCompartilhadasIds());
        for (Despesa d : iniciais) {
            if (Boolean.TRUE.equals(d.getIsFixa())) {
                fixasAtivas.put(chaveUsuarioDescricao(d), criarItemPreviaFamilia(d, usuarioLogado, mesAtual));
            }
        }

        YearMonth cursorYm = YearMonth.of(anoAtual, mesAtual.ordinal() + 1);
        for (int passo = 1; passo <= distancia; passo++) {
            cursorYm = cursorYm.plusMonths(1);
            Mes cursorMes = Mes.values()[cursorYm.getMonthValue() - 1];
            Integer cursorAno = filtrarPorAno ? cursorYm.getYear() : null;
            List<Despesa> reaisNoPasso = buscarDespesasFamiliaParaPrevia(cursorMes, cursorAno, contexto.usuariosComDespesasCompartilhadasIds());

            Set<String> chavesReais = reaisNoPasso.stream()
                    .map(this::chaveUsuarioDescricao)
                    .collect(Collectors.toSet());

            if (passo == distancia) {
                int anoFinal = cursorYm.getYear();
                return fixasAtivas.entrySet().stream()
                        .filter(e -> !chavesReais.contains(e.getKey()))
                        .map(e -> {
                            ItemPreviaFamilia item = e.getValue();
                            return new DespesaFamiliaResponseDTO(
                                    null,
                                    item.descricao(),
                                    item.valor(),
                                    cursorMes,
                                    item.dataVencimento() != null ? item.dataVencimento().plusMonths(1) : null,
                                    true,
                                    item.categoria(),
                                    false,
                                    item.responsavelNome(),
                                    item.pertenceAoUsuarioLogado(),
                                    true,
                                    item.mesOrigem(),
                                    anoFinal,
                                    null,
                                    null
                            );
                        })
                        .sorted(Comparator.comparing(
                                DespesaFamiliaResponseDTO::dataVencimento,
                                Comparator.nullsLast(Comparator.naturalOrder())
                        ))
                        .toList();
            }

            Map<String, ItemPreviaFamilia> proximoEstado = new LinkedHashMap<>();
            for (Map.Entry<String, ItemPreviaFamilia> entry : fixasAtivas.entrySet()) {
                ItemPreviaFamilia item = entry.getValue();
                LocalDate proxData = item.dataVencimento() != null ? item.dataVencimento().plusMonths(1) : null;
                proximoEstado.put(entry.getKey(), new ItemPreviaFamilia(
                        item.descricao(),
                        item.valor(),
                        proxData,
                        item.categoria(),
                        item.responsavelNome(),
                        item.pertenceAoUsuarioLogado(),
                        item.mesOrigem()
                ));
            }

            for (Despesa real : reaisNoPasso) {
                String chave = chaveUsuarioDescricao(real);
                if (Boolean.TRUE.equals(real.getIsFixa())) {
                    proximoEstado.put(chave, criarItemPreviaFamilia(real, usuarioLogado, cursorMes));
                } else {
                    proximoEstado.remove(chave);
                }
            }
            fixasAtivas = proximoEstado;
        }

        return List.of();
    }

    private BigDecimal somarPreviasReceitasFixasFamilia(Mes mesAlvo, Integer anoAlvo, Set<Long> usuariosComRendaIds) {
        if (mesAlvo == null || usuariosComRendaIds == null || usuariosComRendaIds.isEmpty()) {
            return BigDecimal.ZERO;
        }
        int distancia = calcularDistanciaPrevia(mesAlvo, anoAlvo);
        if (distancia < 1) {
            return BigDecimal.ZERO;
        }

        Mes mesAtual = obterMesAtualCalendario();
        int anoAtual = LocalDate.now().getYear();
        boolean filtrarPorAno = anoAlvo != null;

        Map<String, Saldo> fixasAtivas = new LinkedHashMap<>();
        List<Saldo> iniciais = buscarSaldosFamiliaParaPrevia(mesAtual, filtrarPorAno ? anoAtual : null, usuariosComRendaIds);
        for (Saldo s : iniciais) {
            if (Boolean.TRUE.equals(s.getIsFixa())) {
                fixasAtivas.put(chaveSaldoUsuarioDescricao(s), s);
            }
        }

        YearMonth cursorYm = YearMonth.of(anoAtual, mesAtual.ordinal() + 1);
        for (int passo = 1; passo <= distancia; passo++) {
            cursorYm = cursorYm.plusMonths(1);
            Mes cursorMes = Mes.values()[cursorYm.getMonthValue() - 1];
            Integer cursorAno = filtrarPorAno ? cursorYm.getYear() : null;
            List<Saldo> reaisNoPasso = buscarSaldosFamiliaParaPrevia(cursorMes, cursorAno, usuariosComRendaIds);

            Set<String> chavesReais = reaisNoPasso.stream()
                    .map(this::chaveSaldoUsuarioDescricao)
                    .collect(Collectors.toSet());

            if (passo == distancia) {
                return fixasAtivas.entrySet().stream()
                        .filter(e -> !chavesReais.contains(e.getKey()))
                        .map(e -> e.getValue().getValor())
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
            }

            Map<String, Saldo> proximo = new LinkedHashMap<>(fixasAtivas);
            for (Saldo real : reaisNoPasso) {
                String chave = chaveSaldoUsuarioDescricao(real);
                if (Boolean.TRUE.equals(real.getIsFixa())) {
                    proximo.put(chave, real);
                } else {
                    proximo.remove(chave);
                }
            }
            fixasAtivas = proximo;
        }
        return BigDecimal.ZERO;
    }

    private List<Saldo> buscarSaldosFamiliaParaPrevia(Mes mes, Integer ano, Set<Long> usuarioIds) {
        List<Saldo> resultado = (ano == null)
                ? saldoRepository.findByMesAndUsuarioIdIn(mes, usuarioIds)
                : saldoRepository.findByMesAndAnoAndUsuarioIdIn(mes, ano, usuarioIds);
        return Optional.ofNullable(resultado).orElse(List.of());
    }

    private String chaveSaldoUsuarioDescricao(Saldo s) {
        Long uid = s.getUsuario() != null ? s.getUsuario().getId() : 0L;
        String desc = s.getDescricao() == null ? "" : s.getDescricao().trim().toLowerCase(Locale.ROOT);
        return uid + "::" + desc;
    }

    private List<Despesa> buscarDespesasFamiliaParaPrevia(Mes mes, Integer ano, Set<Long> usuarioIds) {
        List<Despesa> resultado = (ano == null)
                ? despesaRepository.findByMesAndUsuarioIdIn(mes, usuarioIds)
                : despesaRepository.findByMesAndAnoAndUsuarioIdIn(mes, ano, usuarioIds);
        return Optional.ofNullable(resultado).orElse(List.of());
    }

    private ItemPreviaFamilia criarItemPreviaFamilia(Despesa d, Usuario usuarioLogado, Mes mesOrigem) {
        return new ItemPreviaFamilia(
                d.getDescricao(),
                d.getValor(),
                d.getDataVencimento(),
                d.getCategoria(),
                d.getUsuario() != null ? d.getUsuario().getNome() : "Família",
                d.getUsuario() != null && d.getUsuario().getId().equals(usuarioLogado.getId()),
                mesOrigem
        );
    }

    private String chaveUsuarioDescricao(Despesa d) {
        Long uid = d.getUsuario() != null ? d.getUsuario().getId() : 0L;
        String desc = d.getDescricao() == null ? "" : d.getDescricao().trim().toLowerCase(Locale.ROOT);
        return uid + "::" + desc;
    }

    protected Mes obterMesAtualCalendario() {
        return Mes.values()[LocalDate.now().getMonthValue() - 1];
    }

    @Transactional
    public DespesaFamiliaResponseDTO pagarDespesaFamilia(Long despesaId) {
        Usuario gestor = exigirUsuarioAutenticado();
        Despesa despesa = exigirDespesaGerenciavelPeloGestor(despesaId, gestor);
        despesa.pagar();
        Despesa salva = despesaRepository.save(despesa);
        return paraDespesaFamiliaDTO(salva, gestor, false);
    }

    @Transactional
    public DespesaFamiliaResponseDTO estornarDespesaFamilia(Long despesaId) {
        Usuario gestor = exigirUsuarioAutenticado();
        Despesa despesa = exigirDespesaGerenciavelPeloGestor(despesaId, gestor);
        despesa.estornar();
        Despesa salva = despesaRepository.save(despesa);
        return paraDespesaFamiliaDTO(salva, gestor, false);
    }

    private Despesa exigirDespesaGerenciavelPeloGestor(Long despesaId, Usuario gestor) {
        List<MembroFamilia> vinculosAceitos = membroFamiliaRepository
                .findByTitularIdOrderByDataCriacaoDesc(gestor.getId())
                .stream()
                .filter(v -> v.getStatus() == StatusFamilia.ACEITO && v.getMembro() != null)
                .toList();

        if (vinculosAceitos.isEmpty()) {
            throw new AccessDeniedException("Apenas o gestor da família pode gerenciar pagamentos no painel familiar");
        }

        ContextoFamiliaAtiva contexto = montarContexto(gestor, vinculosAceitos);

        Despesa despesa = despesaRepository.findById(despesaId)
                .orElseThrow(() -> new NoSuchElementException("Despesa não encontrada"));

        Long donoId = despesa.getUsuario() != null ? despesa.getUsuario().getId() : null;
        if (donoId == null || !contexto.usuariosComDespesasCompartilhadasIds().contains(donoId)) {
            throw new AccessDeniedException("Esta despesa não pertence a um membro ativo com despesas compartilhadas na sua família");
        }

        return despesa;
    }

    private DespesaFamiliaResponseDTO paraDespesaFamiliaDTO(Despesa d, Usuario usuarioLogado, boolean isPrevia) {
        return new DespesaFamiliaResponseDTO(
                d.getId(),
                d.getDescricao(),
                d.getValor(),
                d.getMes(),
                d.getDataVencimento(),
                d.getIsFixa(),
                d.getCategoria(),
                d.getIsPaga(),
                d.getUsuario() != null ? d.getUsuario().getNome() : "Família",
                d.getUsuario() != null && d.getUsuario().getId().equals(usuarioLogado.getId()),
                isPrevia,
                null,
                d.getAno(),
                d.getParcelaAtual(),
                d.getTotalParcelas()
        );
    }

    public ResumoFamiliaResponseDTO calcularResumoFamilia(Mes mes) {
        return calcularResumoFamilia(mes, null);
    }

    public ResumoFamiliaResponseDTO calcularResumoFamilia(Mes mes, Integer ano) {
        Usuario usuario = exigirUsuarioAutenticado();
        ContextoFamiliaAtiva contexto = exigirContextoFamiliaAtiva(usuario);

        BigDecimal receitaTotal = BigDecimal.ZERO;
        BigDecimal receitaRecebida = BigDecimal.ZERO;
        if (!contexto.usuariosComRendaCompartilhadaIds().isEmpty()) {
            List<Saldo> saldos = buscarSaldosFamiliaParaPrevia(mes, ano, contexto.usuariosComRendaCompartilhadaIds());
            BigDecimal receitaLancada = saldos.stream()
                    .map(Saldo::getValor)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            receitaRecebida = saldos.stream()
                    .filter(s -> !Boolean.FALSE.equals(s.getIsRecebida()))
                    .map(Saldo::getValor)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal receitaPreviasFixas = somarPreviasReceitasFixasFamilia(
                    mes, ano, contexto.usuariosComRendaCompartilhadaIds()
            );
            receitaTotal = receitaLancada.add(receitaPreviasFixas);
        }

        List<Despesa> despesasMes = contexto.usuariosComDespesasCompartilhadasIds().isEmpty()
                ? List.of()
                : buscarDespesasFamiliaParaPrevia(mes, ano, contexto.usuariosComDespesasCompartilhadasIds());

        BigDecimal despesasBrutasLancadas = despesasMes.stream()
                .map(Despesa::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal despesasPreviasFixas = montarPreviasFamilia(mes, ano, contexto, usuario).stream()
                .map(DespesaFamiliaResponseDTO::valor)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal despesasBrutas = despesasBrutasLancadas.add(despesasPreviasFixas);

        BigDecimal despesasPagas = despesasMes.stream()
                .filter(d -> Boolean.TRUE.equals(d.getIsPaga()))
                .map(Despesa::getValor)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal saldoCaixaAtual = receitaRecebida.subtract(despesasPagas);
        BigDecimal saldoPrevisto = receitaTotal.subtract(despesasBrutas);

        Status status;
        if (saldoPrevisto.compareTo(BigDecimal.ZERO) < 0) {
            status = Status.DEFICIT;
        } else if (saldoPrevisto.compareTo(BigDecimal.ZERO) == 0) {
            status = Status.LIMITE;
        } else {
            status = Status.POSITIVO;
        }

        return new ResumoFamiliaResponseDTO(
                mes,
                receitaTotal,
                despesasPagas,
                saldoPrevisto,
                status,
                despesasBrutas,
                contexto.todosUsuariosIds().size(),
                saldoCaixaAtual,
                despesasPreviasFixas
        );
    }

    private ContextoFamiliaAtiva exigirContextoFamiliaAtiva(Usuario usuario) {
        // Verifica se o usuário é o titular de uma família com pelo menos 1 membro ACEITO
        List<MembroFamilia> doTitular = membroFamiliaRepository.findByTitularIdOrderByDataCriacaoDesc(usuario.getId())
                .stream()
                .filter(v -> v.getStatus() == StatusFamilia.ACEITO && v.getMembro() != null)
                .toList();

        if (!doTitular.isEmpty()) {
            return montarContexto(usuario, doTitular);
        }

        // Verifica se o usuário é um membro ACEITO na família de outro titular
        List<MembroFamilia> comoMembro = membroFamiliaRepository.findByMembroIdAndStatus(usuario.getId(), StatusFamilia.ACEITO);
        if (!comoMembro.isEmpty()) {
            Usuario titular = comoMembro.getFirst().getTitular();
            List<MembroFamilia> todosAceitos = membroFamiliaRepository.findByTitularIdOrderByDataCriacaoDesc(titular.getId())
                    .stream()
                    .filter(v -> v.getStatus() == StatusFamilia.ACEITO && v.getMembro() != null)
                    .toList();
            return montarContexto(titular, todosAceitos);
        }

        throw new AccessDeniedException("Acesso negado: você não faz parte de uma família ativa");
    }

    private ContextoFamiliaAtiva montarContexto(Usuario titular, List<MembroFamilia> vinculosAceitos) {
        Set<Long> todosIds = new LinkedHashSet<>();
        Set<Long> rendaIds = new LinkedHashSet<>();
        Set<Long> despesasIds = new LinkedHashSet<>();

        todosIds.add(titular.getId());
        if (Boolean.TRUE.equals(vinculosAceitos.getFirst().getTitularCompartilhaRenda())) {
            rendaIds.add(titular.getId());
        }
        if (Boolean.TRUE.equals(vinculosAceitos.getFirst().getTitularCompartilhaDespesas())) {
            despesasIds.add(titular.getId());
        }

        for (MembroFamilia v : vinculosAceitos) {
            if (v.getMembro() != null) {
                todosIds.add(v.getMembro().getId());
                if (Boolean.TRUE.equals(v.getMembroCompartilhaRenda())) {
                    rendaIds.add(v.getMembro().getId());
                }
                if (Boolean.TRUE.equals(v.getMembroCompartilhaDespesas())) {
                    despesasIds.add(v.getMembro().getId());
                }
            }
        }

        return new ContextoFamiliaAtiva(todosIds, rendaIds, despesasIds);
    }

    private MembroFamiliaItemDTO paraItemDTO(MembroFamilia v, boolean exibirToken) {
        String nomeExibicao = (v.getMembro() != null)
                ? v.getMembro().getNome()
                : "Convidado(a) Pendente";

        return new MembroFamiliaItemDTO(
                v.getId(),
                nomeExibicao,
                v.getEmailConvidado(),
                v.getStatus(),
                v.getMembroCompartilhaRenda(),
                v.getMembroCompartilhaDespesas(),
                (exibirToken && v.getStatus() == StatusFamilia.PENDENTE) ? v.getTokenConvite() : null,
                v.getDataExpiracao(),
                false
        );
    }

    private Usuario exigirUsuarioAutenticado() {
        Usuario usuario = AuthService.obterUsuarioAutenticado();
        if (usuario == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        return usuario;
    }

    private record ContextoFamiliaAtiva(
            Set<Long> todosUsuariosIds,
            Set<Long> usuariosComRendaCompartilhadaIds,
            Set<Long> usuariosComDespesasCompartilhadasIds
    ) {}
}

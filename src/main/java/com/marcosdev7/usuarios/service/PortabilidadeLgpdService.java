package com.marcosdev7.usuarios.service;

import com.marcosdev7.familia.domain.StatusFamilia;
import com.marcosdev7.familia.repository.MembroFamiliaRepository;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.investimentos.repository.EstrategiaCarteiraRepository;
import com.marcosdev7.mensageria.repository.MensageriaVinculoRepository;
import com.marcosdev7.planejador.repository.MetaFinanceiraRepository;
import com.marcosdev7.planejador.repository.OrcamentoCategoriaRepository;
import com.marcosdev7.seguranca.AuditoriaSegurancaRepository;
import com.marcosdev7.seguranca.AuditoriaSegurancaService;
import com.marcosdev7.usuarios.domain.Usuario;
import com.marcosdev7.usuarios.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PortabilidadeLgpdService {

    private final UsuarioRepository usuarioRepository;
    private final DespesaRepository despesaRepository;
    private final SaldoRepository saldoRepository;
    private final OrcamentoCategoriaRepository orcamentoRepository;
    private final MetaFinanceiraRepository metaRepository;
    private final EstrategiaCarteiraRepository estrategiaRepository;
    private final MembroFamiliaRepository membroFamiliaRepository;
    private final MensageriaVinculoRepository mensageriaVinculoRepository;
    private final AuditoriaSegurancaRepository auditoriaRepository;
    private final AuditoriaSegurancaService auditoriaService;

    public Map<String, Object> exportarDadosTitular() {
        Usuario autenticado = AuthService.obterUsuarioAutenticado();
        if (autenticado == null) {
            throw new BadCredentialsException("Usuário não autenticado");
        }
        Usuario usuario = usuarioRepository.findById(autenticado.getId())
                .orElse(autenticado);

        auditoriaService.registrarEvento(usuario.getId(), usuario.getEmail(), "PORTABILIDADE_DADOS",
                "Titular exportou dados pessoais e financeiros (LGPD art. 18)");

        Map<String, Object> perfil = new LinkedHashMap<>();
        perfil.put("id", usuario.getId());
        perfil.put("nome", usuario.getNome());
        perfil.put("email", usuario.getEmail());
        perfil.put("emailVerificado", usuario.getEmailVerificado());
        perfil.put("telefone", usuario.getTelefone());
        perfil.put("emailRecuperacao", usuario.getEmailRecuperacao());
        perfil.put("doisFatoresAtivo", Boolean.TRUE.equals(usuario.getDoisFatoresAtivo()));
        perfil.put("tipoDoisFatores", usuario.getTipoDoisFatores());
        perfil.put("plano", usuario.getPlano());
        perfil.put("criadoEm", usuario.getCriadoEm());
        perfil.put("termosAceitosEm", usuario.getTermosAceitosEm());
        perfil.put("versaoTermosAceita", usuario.getVersaoTermosAceita());

        var despesas = despesaRepository.findByUsuarioIdOrderByAnoDescMesAscDataVencimentoAsc(usuario.getId()).stream()
                .map(d -> Map.<String, Object>of(
                        "id", d.getId(),
                        "descricao", d.getDescricao(),
                        "valor", d.getValor(),
                        "mes", d.getMes(),
                        "ano", d.getAno(),
                        "dataVencimento", d.getDataVencimento() != null ? d.getDataVencimento() : "",
                        "categoria", d.getCategoria() != null ? d.getCategoria() : "Outros",
                        "isFixa", Boolean.TRUE.equals(d.getIsFixa()),
                        "isPaga", Boolean.TRUE.equals(d.getIsPaga())
                )).toList();

        var receitas = saldoRepository.findByUsuarioId(usuario.getId()).stream()
                .map(s -> Map.<String, Object>of(
                        "id", s.getId(),
                        "descricao", s.getDescricao(),
                        "valor", s.getValor(),
                        "mes", s.getMes(),
                        "ano", s.getAno() != null ? s.getAno() : "",
                        "isFixa", Boolean.TRUE.equals(s.getIsFixa()),
                        "isRecebida", !Boolean.FALSE.equals(s.getIsRecebida())
                )).toList();

        var orcamentos = orcamentoRepository.findByUsuarioIdOrderByAnoDescMesAscCategoriaAsc(usuario.getId()).stream()
                .map(o -> Map.<String, Object>of(
                        "categoria", o.getCategoria(),
                        "mes", o.getMes(),
                        "ano", o.getAno(),
                        "limiteValor", o.getLimiteValor()
                )).toList();

        var metas = metaRepository.findByUsuarioIdOrderByConcluidaAscCriadoEmDesc(usuario.getId()).stream()
                .map(m -> Map.<String, Object>of(
                        "titulo", m.getTitulo(),
                        "valorAlvo", m.getValorAlvo(),
                        "valorAtual", m.getValorAtual(),
                        "aporteMensalDesejado", m.getAporteMensalDesejado(),
                        "concluida", Boolean.TRUE.equals(m.getConcluida())
                )).toList();

        var estrategia = estrategiaRepository.findByUsuarioId(usuario.getId())
                .map(e -> Map.<String, Object>of(
                        "perfilRisco", e.getPerfilRisco(),
                        "mesesReserva", e.getMesesReserva(),
                        "pctLiquidez", e.getPctLiquidez(),
                        "pctTesouro", e.getPctTesouro(),
                        "pctFiis", e.getPctFiis(),
                        "pctAcoes", e.getPctAcoes(),
                        "tickersMonitorados", e.getTickersMonitorados()
                )).orElse(null);

        var familiaTitular = membroFamiliaRepository.findByTitularIdOrderByDataCriacaoDesc(usuario.getId()).stream()
                .map(v -> Map.<String, Object>of(
                        "emailConvidado", v.getEmailConvidado(),
                        "status", v.getStatus(),
                        "compartilhaRenda", Boolean.TRUE.equals(v.getTitularCompartilhaRenda()),
                        "compartilhaDespesas", Boolean.TRUE.equals(v.getTitularCompartilhaDespesas())
                )).toList();

        var familiaMembro = membroFamiliaRepository.findByMembroIdAndStatus(usuario.getId(), StatusFamilia.ACEITO).stream()
                .map(v -> Map.<String, Object>of(
                        "titularNome", v.getTitular().getNome(),
                        "status", v.getStatus(),
                        "compartilhaRenda", Boolean.TRUE.equals(v.getMembroCompartilhaRenda()),
                        "compartilhaDespesas", Boolean.TRUE.equals(v.getMembroCompartilhaDespesas())
                )).toList();

        var mensageria = mensageriaVinculoRepository.findByUsuarioId(usuario.getId())
                .map(m -> Map.<String, Object>of(
                        "canal", m.getCanal(),
                        "ativo", Boolean.TRUE.equals(m.getAtivo()),
                        "notificarVencimentos", Boolean.TRUE.equals(m.getNotificarVencimentos())
                )).orElse(null);

        var eventosSeguranca = auditoriaRepository.findTop50ByUsuarioIdOrderByCriadoEmDesc(usuario.getId()).stream()
                .map(a -> Map.<String, Object>of(
                        "evento", a.getEvento(),
                        "detalhes", a.getDetalhes() != null ? a.getDetalhes() : "",
                        "criadoEm", a.getCriadoEm()
                )).toList();

        Map<String, Object> exportacao = new LinkedHashMap<>();
        exportacao.put("geradoEm", Instant.now().toString());
        exportacao.put("formato", "LGPD_ART_18_PORTABILIDADE_JSON_V1");
        exportacao.put("titular", perfil);
        exportacao.put("despesas", despesas);
        exportacao.put("receitas", receitas);
        exportacao.put("orcamentos", orcamentos);
        exportacao.put("metas", metas);
        exportacao.put("estrategiaInvestimentos", estrategia);
        exportacao.put("familiaComoTitular", familiaTitular);
        exportacao.put("familiaComoMembro", familiaMembro);
        exportacao.put("mensageria", mensageria);
        exportacao.put("eventosSeguranca", eventosSeguranca);
        return exportacao;
    }
}

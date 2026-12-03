package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.repository.SaldoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AgendadorService {

    private final DespesaRepository despesaRepository;
    private final SaldoRepository saldoRepository;

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void projetarAoIniciarSeNecessario() {
        projetarDespesasMesSeguinte();
    }

    @Scheduled(cron = "0 0 0 1 * *")
    @Transactional
    public void projetarDespesasMesSeguinte() {
        YearMonth atual = obterMesAnoAtual();
        YearMonth anterior = atual.minusMonths(1);
        Mes mesAtual = Mes.values()[atual.getMonthValue() - 1];
        Mes mesAnterior = Mes.values()[anterior.getMonthValue() - 1];
        int anoAtual = atual.getYear();
        int anoAnterior = anterior.getYear();

        var despesasFixas = Optional.ofNullable(
                despesaRepository.findByIsFixaTrueAndMesAndAno(mesAnterior, anoAnterior)
        ).orElse(List.of());
        despesasFixas.forEach(d -> {
            if (d.getUsuario() != null) {
                String chaveDesc = normalizarDescricao(d.getDescricao());
                boolean jaExiste = despesaRepository.findByMesAndAnoAndUsuarioId(mesAtual, anoAtual, d.getUsuario().getId())
                        .stream()
                        .anyMatch(ex -> normalizarDescricao(ex.getDescricao()).equals(chaveDesc));
                if (jaExiste) {
                    return;
                }
            }

            LocalDate proximaData = d.getDataVencimento() != null
                    ? d.getDataVencimento().plusMonths(1)
                    : LocalDate.of(anoAtual, atual.getMonthValue(), 1);

            Despesa novaDespesa = new Despesa(
                    d.getDescricao(),
                    mesAtual,
                    anoAtual,
                    d.getValor(),
                    d.getIsFixa(),
                    proximaData,
                    d.getCategoria()
            );
            novaDespesa.setUsuario(d.getUsuario());

            despesaRepository.save(novaDespesa);
        });

        projetarReceitasFixasMesSeguinte(mesAnterior, anoAnterior, mesAtual, anoAtual);
    }

    private void projetarReceitasFixasMesSeguinte(Mes mesAnterior, int anoAnterior, Mes mesAtual, int anoAtual) {
        var receitasFixas = Optional.ofNullable(
                saldoRepository.findByIsFixaTrueAndMesAndAno(mesAnterior, anoAnterior)
        ).orElse(List.of());
        receitasFixas.forEach(s -> {
            if (s.getUsuario() != null) {
                String chaveDesc = normalizarDescricao(s.getDescricao());
                boolean jaExiste = saldoRepository.findByMesAndAnoAndUsuarioId(mesAtual, anoAtual, s.getUsuario().getId())
                        .stream()
                        .anyMatch(ex -> normalizarDescricao(ex.getDescricao()).equals(chaveDesc));
                if (jaExiste) {
                    return;
                }
            }

            Saldo novaReceita = new Saldo(
                    s.getDescricao(),
                    s.getValor(),
                    mesAtual,
                    anoAtual,
                    true,
                    true
            );
            novaReceita.setUsuario(s.getUsuario());

            saldoRepository.save(novaReceita);
        });
    }

    protected YearMonth obterMesAnoAtual() {
        return YearMonth.now();
    }

    private String normalizarDescricao(String descricao) {
        return descricao == null ? "" : descricao.trim().toLowerCase(Locale.ROOT);
    }
}

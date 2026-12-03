package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.repository.DespesaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AgendadorService {

    private final DespesaRepository despesaRepository;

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

        var despesasFixas = despesaRepository.findByIsFixaTrueAndMesAndAno(mesAnterior, anoAnterior);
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
    }

    protected YearMonth obterMesAnoAtual() {
        return YearMonth.now();
    }

    private String normalizarDescricao(String descricao) {
        return descricao == null ? "" : descricao.trim().toLowerCase(Locale.ROOT);
    }
}

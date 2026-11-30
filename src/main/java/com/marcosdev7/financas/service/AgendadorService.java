package com.marcosdev7.financas.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.repository.DespesaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AgendadorService {

    private final DespesaRepository despesaRepository;

    @Scheduled(cron = "0 0 0 1 * *")
    public void projetarDespesasMesSeguinte() {

        Mes mesAtual = Mes.values()[LocalDate.now().getMonthValue() - 1];
        Mes mesAnterior = mesAtual.anterior();
        var despesasFixas = despesaRepository.findByIsFixaTrueAndMes(mesAnterior);
        despesasFixas.forEach(d -> {
            Mes proximoMes = d.getMes().proximo();
            if (d.getUsuario() != null) {
                String chaveDesc = d.getDescricao() == null ? "" : d.getDescricao().trim().toLowerCase(Locale.ROOT);
                boolean jaExiste = despesaRepository.findByMesAndUsuarioId(proximoMes, d.getUsuario().getId())
                        .stream()
                        .anyMatch(ex -> ex.getDescricao() != null
                                && ex.getDescricao().trim().toLowerCase(Locale.ROOT).equals(chaveDesc));
                if (jaExiste) {
                    return;
                }
            }

            LocalDate proximaData = d.getDataVencimento() != null
                    ? d.getDataVencimento().plusMonths(1)
                    : LocalDate.now().withDayOfMonth(1);

            Despesa novaDespesa = new Despesa(
                    d.getDescricao(),
                    proximoMes,
                    d.getValor(),
                    d.getIsFixa(),
                    proximaData,
                    d.getCategoria()
            );
            novaDespesa.setUsuario(d.getUsuario());

            despesaRepository.save(novaDespesa);
        });
    }
}

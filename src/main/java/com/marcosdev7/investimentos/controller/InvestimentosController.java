package com.marcosdev7.investimentos.controller;

import com.marcosdev7.investimentos.dto.CarteiraInvestimentosResponseDTO;
import com.marcosdev7.investimentos.dto.EstrategiaCarteiraRequestDTO;
import com.marcosdev7.investimentos.service.InvestimentosService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequiredArgsConstructor
@Tag(name = "Investimentos (PRO)", description = "Monitoramento de mercado, Reserva de Emergência em CDB e balanceador de carteira")
@RequestMapping("/investimentos")
public class InvestimentosController {

    private final InvestimentosService investimentosService;

    @Operation(summary = "Obtém diagnóstico da carteira, indicadores do BCB/Tesouro/B3 e plano de aporte mensal")
    @GetMapping("/resumo")
    public ResponseEntity<CarteiraInvestimentosResponseDTO> obterResumo(
            @RequestParam(required = false) BigDecimal aporte) {
        return ResponseEntity.ok(investimentosService.obterResumoCarteira(aporte));
    }

    @Operation(summary = "Salva percentuais da carteira-alvo, meses de reserva e ativos B3 monitorados")
    @PutMapping("/estrategia")
    public ResponseEntity<CarteiraInvestimentosResponseDTO> salvarEstrategia(
            @RequestBody @Valid EstrategiaCarteiraRequestDTO dto) {
        return ResponseEntity.ok(investimentosService.salvarEstrategia(dto));
    }
}

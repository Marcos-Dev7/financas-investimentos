package com.marcosdev7.investimentos.controller;

import com.marcosdev7.investimentos.domain.PerfilRiscoInvestimento;
import com.marcosdev7.investimentos.dto.CarteiraInvestimentosResponseDTO;
import com.marcosdev7.investimentos.dto.ConsultorIaRequestDTO;
import com.marcosdev7.investimentos.dto.ConsultorIaResponseDTO;
import com.marcosdev7.investimentos.dto.EstrategiaCarteiraRequestDTO;
import com.marcosdev7.investimentos.dto.PerfilEstrategiaSugeridaDTO;
import com.marcosdev7.investimentos.service.ConsultorIaService;
import com.marcosdev7.investimentos.service.InvestimentosService;
import com.marcosdev7.mensageria.service.MensageriaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@Tag(name = "Investimentos (PRO)", description = "Monitoramento de mercado, Reserva de Emergência em CDB e balanceador de carteira")
@RequestMapping("/investimentos")
public class InvestimentosController {

    private final InvestimentosService investimentosService;
    private final ConsultorIaService consultorIaService;

    @Autowired(required = false)
    private MensageriaService mensageriaService;

    @Operation(summary = "Lista os perfis de risco (Conservador, Moderado, Arrojado e Método ARCA) com suas estratégias")
    @GetMapping("/perfis")
    public ResponseEntity<List<PerfilEstrategiaSugeridaDTO>> listarPerfis() {
        return ResponseEntity.ok(investimentosService.listarPerfisDisponiveis());
    }

    @Operation(summary = "Obtém diagnóstico da carteira, indicadores do BCB/Tesouro/B3 e plano de aporte mensal")
    @GetMapping("/resumo")
    public ResponseEntity<CarteiraInvestimentosResponseDTO> obterResumo(
            @RequestParam(required = false) BigDecimal aporte) {
        return ResponseEntity.ok(investimentosService.obterResumoCarteira(aporte));
    }

    @Operation(summary = "Salva percentuais da carteira-alvo, perfil de risco, meses de reserva e ativos B3 monitorados")
    @PutMapping("/estrategia")
    public ResponseEntity<CarteiraInvestimentosResponseDTO> salvarEstrategia(
            @RequestBody @Valid EstrategiaCarteiraRequestDTO dto) {
        return ResponseEntity.ok(investimentosService.salvarEstrategia(dto));
    }

    @Operation(summary = "Aplica automaticamente a estratégia recomendada para o perfil de risco escolhido")
    @PostMapping("/estrategia/perfil/{perfil}")
    public ResponseEntity<CarteiraInvestimentosResponseDTO> aplicarPerfil(
            @PathVariable PerfilRiscoInvestimento perfil) {
        return ResponseEntity.ok(investimentosService.aplicarPerfilRisco(perfil));
    }

    @Operation(summary = "Gera análise inteligente da carteira (Barsi, Buffett e ARCA) com Gemini IA (PRO)")
    @PostMapping("/consultor-ia")
    public ResponseEntity<ConsultorIaResponseDTO> consultarIa(
            @RequestBody(required = false) @Valid ConsultorIaRequestDTO request) {
        String pergunta = request != null ? request.pergunta() : null;
        String lente = request != null ? request.lente() : "COMPLETA";
        return ResponseEntity.ok(consultorIaService.analisarCarteira(pergunta, lente));
    }

    @Operation(summary = "Envia agora para o Telegram vinculado os alertas de compra (Preço Teto Barsi / Desconto Buffett / Tesouro)")
    @PostMapping("/alertar-telegram")
    public ResponseEntity<Map<String, Object>> enviarAlertasTelegramAgora() {
        if (mensageriaService == null) {
            return ResponseEntity.ok(Map.of("enviado", false));
        }
        boolean enviado = mensageriaService.enviarAlertaOportunidadesUsuarioAtual();
        return ResponseEntity.ok(Map.of("enviado", enviado));
    }
}

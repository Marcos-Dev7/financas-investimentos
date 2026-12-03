package com.marcosdev7.financas.controller;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.dto.DespesaRequestDTO;
import com.marcosdev7.financas.dto.DespesaResponseDTO;
import com.marcosdev7.financas.service.DespesaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Despesas", description = "Gestão de gastos fixos e variáveis")
@RequestMapping("/despesas")
public class DespesaController {

    private final DespesaService despesaService;

    @Operation(summary = "Lista despesas do usuário",
            description = "Retorna as despesas paginadas, permitindo filtrar por mês e ano.")
    @GetMapping
    public ResponseEntity<Page<DespesaResponseDTO>> listarDespesas(
            @ParameterObject @PageableDefault(size = 10, sort = "dataVencimento") Pageable paginacao,
            @RequestParam(required = false) Mes mes,
            @RequestParam(required = false) Integer ano){
        if (mes == null && ano == null) {
            return ResponseEntity.ok(despesaService.listarDespesas(paginacao));
        }
        return ResponseEntity.ok(despesaService.listarDespesas(paginacao, mes, ano));
    }

    @Operation(summary = "Prévia de despesas fixas para o próximo mês",
            description = "Retorna despesas fixas do mês atual que aguardam a virada automática do dia 1º para serem consolidadas no mês seguinte.")
    @GetMapping("/previas")
    public ResponseEntity<List<DespesaResponseDTO>> listarPreviasMes(
            @RequestParam Mes mes,
            @RequestParam(required = false) Integer ano) {
        if (ano == null) {
            return ResponseEntity.ok(despesaService.listarPreviasMes(mes));
        }
        return ResponseEntity.ok(despesaService.listarPreviasMes(mes, ano));
    }

    @Operation(summary = "Cadastra uma nova despesa",
            description = "Cria um registro de gasto vinculado a um mês específico. Por padrão, nasce como 'isPaga = false'.")
    @PostMapping
    public ResponseEntity<Void> cadastrarDespesas(@RequestBody @Valid DespesaRequestDTO despesaDTO) {
        despesaService.cadastrarDespesas(despesaDTO);
        return ResponseEntity.status(201).build();
    }

    @Operation(summary = "Atualiza uma despesa",
            description = "Altera os dados de uma despesa existente através do ID.")
    @PutMapping("/{id}")
    public ResponseEntity<DespesaResponseDTO> atualizarDespesas(@PathVariable Long id, @RequestBody @Valid DespesaRequestDTO despesaDTO){
        return ResponseEntity.ok(despesaService.atualizarDespesas(id, despesaDTO));
    }

    @Operation(summary = "Dar baixa em uma despesa",
            description = "Altera o status da despesa para Paga, permitindo que ela entre no cálculo da Sobra Livre.")
    @PatchMapping("/{id}/pagar")
    public ResponseEntity<DespesaResponseDTO> pagar(@PathVariable Long id) {
        return ResponseEntity.ok(despesaService.pagarDespesa(id));
    }

    @Operation(summary = "Estorna um pagamento",
            description = "Retorna o status da despesa para 'não paga' (isPaga = false).")
    @PatchMapping("/{id}/estornar")
    public ResponseEntity<DespesaResponseDTO> estornar(@PathVariable Long id) {
        return ResponseEntity.ok(despesaService.estornarDespesa(id));
    }

    @Operation(summary = "Remove uma despesa",
            description = "Exclui permanentemente o registro da despesa (ou toda a série parcelada quando apagarGrupo=true).")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> ApagarDespesas(
            @PathVariable Long id,
            @RequestParam(defaultValue = "false") boolean apagarGrupo){
        if (!apagarGrupo) {
            despesaService.deletarDespesas(id);
        } else {
            despesaService.deletarDespesas(id, true);
        }
        return ResponseEntity.noContent().build();
    }
}

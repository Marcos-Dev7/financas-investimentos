package com.marcosdev7.financas.controller;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.dto.SaldoRequestDTO;
import com.marcosdev7.financas.dto.SaldoResponseDTO;
import com.marcosdev7.financas.service.SaldoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Saldos", description = "Gestão de entradas e receitas familiares")
@RequestMapping("/saldos")
public class SaldoController {
    private final SaldoService saldoService;

    @Operation(summary = "Lista todos os saldos",
            description = "Retorna todas as fontes de renda cadastradas.")
    @GetMapping
    public ResponseEntity<List<SaldoResponseDTO>> listarSaldos() {
        return ResponseEntity.ok(saldoService.listarSaldos());
    }

    @Operation(summary = "Prévia de receitas fixas futuras",
            description = "Retorna receitas fixas que aguardam a virada automática do mês.")
    @GetMapping("/previas")
    public ResponseEntity<List<SaldoResponseDTO>> listarPreviasReceitas(
            @RequestParam Mes mes,
            @RequestParam Integer ano) {
        return ResponseEntity.ok(saldoService.listarPreviasReceitasMes(mes, ano));
    }

    @Operation(summary = "Cadastra uma nova renda",
            description = "Registra uma entrada única, fixa mensal ou parcelada (ex.: valor a receber).")
    @PostMapping
    public ResponseEntity<Void> cadastrarSaldo(@RequestBody @Valid SaldoRequestDTO saldoRequestDTO){
        saldoService.cadastrarSaldo(saldoRequestDTO);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @Operation(summary = "Deleta os saldos",
            description = "Deleta uma receita (ou toda a série parcelada quando apagarGrupo=true).")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> apagarSaldos(
            @PathVariable Long id,
            @RequestParam(defaultValue = "false") boolean apagarGrupo){
        if (!apagarGrupo) {
            saldoService.deletarSaldos(id);
        } else {
            saldoService.deletarSaldos(id, true);
        }
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Atualiza um saldo",
            description = "Altera os dados de um saldo existente através do ID.")
    @PutMapping("/{id}")
    public ResponseEntity<SaldoResponseDTO> atualizarSaldos(@PathVariable Long id, @RequestBody @Valid SaldoRequestDTO saldoDTO){
        return ResponseEntity.ok(saldoService.atualizarSaldos(id, saldoDTO));
    }

    @Operation(summary = "Confirma o recebimento de uma receita/dívida",
            description = "Marca a receita como recebida (isRecebida = true), entrando no saldo em caixa.")
    @PatchMapping("/{id}/receber")
    public ResponseEntity<SaldoResponseDTO> marcarRecebido(@PathVariable Long id) {
        return ResponseEntity.ok(saldoService.marcarComoRecebido(id));
    }

    @Operation(summary = "Estorna o recebimento de uma receita",
            description = "Retorna a receita para 'A receber' (isRecebida = false).")
    @PatchMapping("/{id}/estornar")
    public ResponseEntity<SaldoResponseDTO> estornarRecebimento(@PathVariable Long id) {
        return ResponseEntity.ok(saldoService.estornarRecebimento(id));
    }
}

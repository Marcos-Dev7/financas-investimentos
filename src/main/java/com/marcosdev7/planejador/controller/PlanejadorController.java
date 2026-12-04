package com.marcosdev7.planejador.controller;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.planejador.dto.*;
import com.marcosdev7.planejador.service.ExtratoImportadorService;
import com.marcosdev7.planejador.service.PlanejadorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequiredArgsConstructor
@Tag(name = "Planejador Financeiro", description = "Orçamentos por categoria, metas financeiras, projeção e importação de extratos")
@RequestMapping("/planejador")
public class PlanejadorController {

    private final PlanejadorService planejadorService;
    private final ExtratoImportadorService extratoImportadorService;

    @Operation(summary = "Resumo de orçamento e regra 50/30/20 do mês")
    @GetMapping("/resumo")
    public ResponseEntity<ResumoPlanejadorResponseDTO> obterResumo(
            @RequestParam Mes mes,
            @RequestParam(required = false) Integer ano) {
        return ResponseEntity.ok(planejadorService.obterResumo(mes, ano));
    }

    @Operation(summary = "Cria ou atualiza um teto de orçamento por categoria")
    @PostMapping("/orcamentos")
    public ResponseEntity<OrcamentoItemResponseDTO> salvarOrcamento(@RequestBody @Valid OrcamentoRequestDTO dto) {
        return ResponseEntity.ok(planejadorService.salvarOrcamento(dto));
    }

    @Operation(summary = "Remove um teto de orçamento")
    @DeleteMapping("/orcamentos/{id}")
    public ResponseEntity<Void> removerOrcamento(@PathVariable Long id) {
        planejadorService.removerOrcamento(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Lista as metas financeiras do usuário")
    @GetMapping("/metas")
    public ResponseEntity<List<MetaFinanceiraResponseDTO>> listarMetas() {
        return ResponseEntity.ok(planejadorService.listarMetas());
    }

    @Operation(summary = "Cadastra uma nova meta financeira")
    @PostMapping("/metas")
    public ResponseEntity<MetaFinanceiraResponseDTO> criarMeta(@RequestBody @Valid MetaFinanceiraRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(planejadorService.criarMeta(dto));
    }

    @Operation(summary = "Atualiza os valores ou nome de uma meta financeira existente")
    @PutMapping("/metas/{id}")
    public ResponseEntity<MetaFinanceiraResponseDTO> atualizarMeta(
            @PathVariable Long id,
            @RequestBody @Valid MetaFinanceiraRequestDTO dto) {
        return ResponseEntity.ok(planejadorService.atualizarMeta(id, dto));
    }

    @Operation(summary = "Registra um aporte em uma meta")
    @PostMapping("/metas/{id}/aportar")
    public ResponseEntity<MetaFinanceiraResponseDTO> aportarMeta(
            @PathVariable Long id,
            @RequestBody @Valid AporteMetaRequestDTO dto) {
        return ResponseEntity.ok(planejadorService.registrarAporte(id, dto));
    }

    @Operation(summary = "Exclui uma meta financeira")
    @DeleteMapping("/metas/{id}")
    public ResponseEntity<Void> removerMeta(@PathVariable Long id) {
        planejadorService.removerMeta(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Projeta receitas, despesas fixas/parceladas e sobra nos próximos meses")
    @GetMapping("/projecao")
    public ResponseEntity<List<ProjecaoMesResponseDTO>> obterProjecao(
            @RequestParam(defaultValue = "6") int meses) {
        return ResponseEntity.ok(planejadorService.projetarProximosMeses(meses));
    }

    @Operation(summary = "Lê arquivo CSV, OFX ou PDF e retorna prévia deduplicada")
    @PostMapping("/importar/preview")
    public ResponseEntity<List<ItemImportadoPreviewDTO>> previewArquivo(@RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(extratoImportadorService.gerarPreviewArquivo(file));
    }

    @Operation(summary = "Confirma a gravação dos itens importados")
    @PostMapping("/importar/confirmar")
    public ResponseEntity<ResultadoImportacaoDTO> confirmarImportacao(
            @RequestBody @Valid ConfirmarImportacaoRequestDTO request) {
        return ResponseEntity.ok(extratoImportadorService.confirmarImportacao(request));
    }
}

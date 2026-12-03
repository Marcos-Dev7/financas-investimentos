package com.marcosdev7.planejador.service;

import com.marcosdev7.financas.domain.Despesa;
import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.financas.domain.Saldo;
import com.marcosdev7.financas.repository.DespesaRepository;
import com.marcosdev7.financas.repository.SaldoRepository;
import com.marcosdev7.planejador.dto.*;
import com.marcosdev7.planejador.repository.TransacaoImportadaRepository;
import com.marcosdev7.usuarios.domain.Usuario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExtratoImportadorServiceTest {

    @Mock
    private TransacaoImportadaRepository transacaoImportadaRepository;
    @Mock
    private DespesaRepository despesaRepository;
    @Mock
    private SaldoRepository saldoRepository;

    @InjectMocks
    private ExtratoImportadorService service;

    private final Usuario usuario = new Usuario(1L, "Marcos", "marcos@email.com", "hash");

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(usuario, null, usuario.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Deve parsear CSV brasileiro, categorizar automaticamente e neutralizar fórmula CSV Injection")
    void deveParsearCsvESanitizarFormula() {
        String csv = "Data;Descrição;Valor\n"
                + "02/12/2026;=CMD('calc') UBER *TRIP;-29,90\n"
                + "02/12/2026;SALARIO EMPRESA;5.000,00\n";
        MockMultipartFile file = new MockMultipartFile("file", "extrato.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        when(transacaoImportadaRepository.findExistingExternalIds(eq(1L), eq("CSV"), anyList())).thenReturn(Set.of());

        List<ItemImportadoPreviewDTO> preview = service.gerarPreviewArquivo(file);

        assertThat(preview).hasSize(2);
        assertThat(preview.get(0).descricao()).doesNotStartWith("=");
        assertThat(preview.get(0).tipo()).isEqualTo("DESPESA");
        assertThat(preview.get(0).categoriaSugerida()).isEqualTo("Transporte");
        assertThat(preview.get(0).valor()).isEqualByComparingTo("29.90");
        assertThat(preview.get(1).tipo()).isEqualTo("RECEITA");
        assertThat(preview.get(1).valor()).isEqualByComparingTo("5000.00");
    }

    @Test
    @DisplayName("Anti-XXE: deve rejeitar arquivo OFX com declaração DOCTYPE ou ENTITY")
    void deveRejeitarOfxComDoctypeOuEntity() {
        String ofxMalicioso = "<?xml version=\"1.0\"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><OFX></OFX>";
        MockMultipartFile file = new MockMultipartFile("file", "extrato.ofx", "application/x-ofx", ofxMalicioso.getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> service.gerarPreviewArquivo(file))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("declarações XML não permitidas");
    }

    @Test
    @DisplayName("Deve ignorar itens já importados anteriormente mantendo idempotência")
    void deveDeduplicarNaConfirmacaoDeImportacao() {
        when(transacaoImportadaRepository.findExistingExternalIds(eq(1L), eq("OFX"), anyList()))
                .thenReturn(Set.of("TX-EXISTENTE"));
        when(despesaRepository.save(any(Despesa.class))).thenAnswer(inv -> {
            Despesa d = inv.getArgument(0);
            return new Despesa(50L, d.getDescricao(), d.getMes(), d.getDataVencimento(), false, false, d.getValor(), d.getCategoria());
        });

        ConfirmarImportacaoRequestDTO req = new ConfirmarImportacaoRequestDTO("OFX", List.of(
                new ConfirmarImportacaoItemDTO("TX-EXISTENTE", "Uber", new BigDecimal("25.00"), "DESPESA", LocalDate.of(2026, 12, 1), "Transporte", false),
                new ConfirmarImportacaoItemDTO("TX-NOVA", "iFood", new BigDecimal("49.90"), "DESPESA", LocalDate.of(2026, 12, 2), "Alimentação", false)
        ));

        ResultadoImportacaoDTO resp = service.confirmarImportacao(req);

        assertThat(resp.importados()).isEqualTo(1);
        assertThat(resp.duplicadosIgnorados()).isEqualTo(1);
        verify(despesaRepository, times(1)).save(any(Despesa.class));
        verify(saldoRepository, never()).save(any(Saldo.class));
    }

    @Test
    @DisplayName("Deve extrair receitas e despesas de extrato bancário em PDF ignorando linhas de saldo")
    void deveParsearExtratoBancarioEmPdf() throws Exception {
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.setLeading(16f);
                cs.newLineAtOffset(40, 740);
                for (String line : List.of(
                        "01 DEZ 2026",
                        "Total de entradas + 1.500,00",
                        "Transferencia recebida pelo Pix 1.500,00",
                        "02 DEZ 2026",
                        "Total de saidas - 45,90",
                        "Compra no debito Supermercado Central 45,90",
                        "Saldo final R$ 1.454,10"
                )) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(baos);
            pdfBytes = baos.toByteArray();
        }

        MockMultipartFile pdf = new MockMultipartFile("file", "NU_448317783.pdf", "application/pdf", pdfBytes);
        when(transacaoImportadaRepository.findExistingExternalIds(eq(1L), eq("PDF"), anyList())).thenReturn(Set.of());

        List<ItemImportadoPreviewDTO> preview = service.gerarPreviewArquivo(pdf);

        assertThat(preview).hasSize(2);
        assertThat(preview.get(0).origem()).isEqualTo("PDF");
        assertThat(preview.get(0).tipo()).isEqualTo("RECEITA");
        assertThat(preview.get(0).valor()).isEqualByComparingTo("1500.00");
        assertThat(preview.get(0).data()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(preview.get(1).tipo()).isEqualTo("DESPESA");
        assertThat(preview.get(1).valor()).isEqualByComparingTo("45.90");
        assertThat(preview.get(1).categoriaSugerida()).isEqualTo("Alimentação");
        assertThat(preview.get(1).data()).isEqualTo(LocalDate.of(2026, 12, 2));
    }

    @Test
    @DisplayName("Deve rejeitar arquivo com extensão .pdf sem assinatura mágica %PDF-")
    void deveRejeitarPdfFalso() {
        MockMultipartFile falso = new MockMultipartFile("file", "falso.pdf", "application/pdf", "NAO_EH_PDF".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> service.gerarPreviewArquivo(falso))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("inválido ou corrompido");
    }

    @Test
    @DisplayName("Deve detectar transferência própria e conciliar despesa pendente existente ao confirmar importação")
    void deveDetectarTransferenciaPropriaEConciliarDespesaPendente() {
        Despesa pendenteInternet = new Despesa(77L, "Internet Fibra", Mes.DEZEMBRO, LocalDate.of(2026, 12, 5), false, true, new BigDecimal("120.00"), "Assinaturas");
        when(despesaRepository.findByMesAndAnoAndUsuarioId(Mes.DEZEMBRO, 2026, 1L)).thenReturn(List.of(pendenteInternet));
        when(transacaoImportadaRepository.findExistingExternalIds(eq(1L), eq("CSV"), anyList())).thenReturn(Set.of());

        String csv = "Data;Descrição;Valor\n"
                + "02/12/2026;Transferência enviada pelo Pix MARCOS DE SOUSA;-45,00\n"
                + "03/12/2026;PAGAMENTO INTERNET;-120,00\n";
        MockMultipartFile file = new MockMultipartFile("file", "extrato.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        List<ItemImportadoPreviewDTO> preview = service.gerarPreviewArquivo(file);
        assertThat(preview).hasSize(2);
        assertThat(preview.get(0).transferenciaInterna()).isTrue();
        assertThat(preview.get(1).transferenciaInterna()).isFalse();
        assertThat(preview.get(1).despesaConciliavelId()).isEqualTo(77L);

        when(transacaoImportadaRepository.findExistingExternalIds(eq(1L), eq("CSV"), anyList())).thenReturn(Set.of());
        when(despesaRepository.findByIdAndUsuarioId(77L, 1L)).thenReturn(Optional.of(pendenteInternet));
        when(despesaRepository.save(pendenteInternet)).thenReturn(pendenteInternet);

        ConfirmarImportacaoRequestDTO req = new ConfirmarImportacaoRequestDTO("CSV", List.of(
                new ConfirmarImportacaoItemDTO("TX-CONC", "PAGAMENTO INTERNET", new BigDecimal("120.00"), "DESPESA", LocalDate.of(2026, 12, 3), "Assinaturas", false, true, 77L)
        ));
        ResultadoImportacaoDTO resultado = service.confirmarImportacao(req);

        assertThat(resultado.importados()).isEqualTo(1);
        assertThat(pendenteInternet.getIsPaga()).isTrue();
        verify(despesaRepository, times(1)).save(pendenteInternet);
    }
}

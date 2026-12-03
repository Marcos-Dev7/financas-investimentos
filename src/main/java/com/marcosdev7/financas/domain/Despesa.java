package com.marcosdev7.financas.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.marcosdev7.financas.dto.DespesaRequestDTO;
import com.marcosdev7.usuarios.domain.Usuario;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "usuario")
@JsonPropertyOrder({"id", "descricao", "mes", "valor"})
@Entity
@Table(name = "despesas")
public class Despesa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String descricao;
    @Enumerated(EnumType.STRING)
    private Mes mes;
    @Column(nullable = false)
    private Integer ano;
    private LocalDate dataVencimento;
    @Column(nullable = false)
    private Boolean isPaga = false;
    private Boolean isFixa;
    private BigDecimal valor;
    private String categoria;
    private Integer parcelaAtual;
    private Integer totalParcelas;
    @Column(length = 36)
    private String grupoParcelamento;

    @Setter
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;

    public Despesa(Long id, String descricao, Mes mes, LocalDate dataVencimento, Boolean isPaga, Boolean isFixa, BigDecimal valor, String categoria) {
        this.id = id;
        this.descricao = descricao;
        this.mes = mes;
        this.ano = resolverAno(null, dataVencimento);
        this.dataVencimento = dataVencimento;
        this.isPaga = isPaga;
        this.isFixa = isFixa;
        this.valor = valor;
        this.categoria = categoria;
    }

    public Despesa(String descricao, Mes mes, BigDecimal valor, Boolean isFixa, LocalDate dataVencimento, String categoria) {
        this(descricao, mes, resolverAno(null, dataVencimento), valor, isFixa, dataVencimento, categoria);
    }

    public Despesa(String descricao, Mes mes, Integer ano, BigDecimal valor, Boolean isFixa, LocalDate dataVencimento, String categoria) {
        this.descricao = descricao;
        this.mes = mes;
        this.ano = resolverAno(ano, dataVencimento);
        this.valor = valor;
        this.isFixa = isFixa;
        this.categoria = categoria;
        this.dataVencimento = dataVencimento;
    }

    public void definirAno(Integer ano) {
        this.ano = resolverAno(ano, this.dataVencimento);
    }

    public void definirParcelamento(Integer parcelaAtual, Integer totalParcelas, String grupoParcelamento) {
        this.parcelaAtual = parcelaAtual;
        this.totalParcelas = totalParcelas;
        this.grupoParcelamento = grupoParcelamento;
    }

    private static Integer resolverAno(Integer ano, LocalDate dataVencimento) {
        if (ano != null) {
            return ano;
        }
        return dataVencimento != null ? dataVencimento.getYear() : Year.now().getValue();
    }

    public void atualizarInformacoes(DespesaRequestDTO despesaRequestDTO) {
        if (despesaRequestDTO.descricao() != null) {this.descricao = despesaRequestDTO.descricao();}
        if (despesaRequestDTO.mes() != null) {this.mes = despesaRequestDTO.mes();}
        if (despesaRequestDTO.ano() != null) {this.ano = despesaRequestDTO.ano();}
        if (despesaRequestDTO.valor() != null) {this.valor = despesaRequestDTO.valor();}
        if (despesaRequestDTO.dataVencimento() != null) {
            this.dataVencimento = despesaRequestDTO.dataVencimento();
            if (despesaRequestDTO.ano() == null && this.ano == null) {
                this.ano = despesaRequestDTO.dataVencimento().getYear();
            }
        }
        if (despesaRequestDTO.isFixa() != null) {this.isFixa = despesaRequestDTO.isFixa();}
        if (despesaRequestDTO.categoria() != null) {this.categoria = despesaRequestDTO.categoria();}
    }

    public void pagar(){
        this.isPaga = true;
    }

    public void estornar() {
        this.isPaga = false;
    }
}

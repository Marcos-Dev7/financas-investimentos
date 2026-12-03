package com.marcosdev7.financas.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.marcosdev7.financas.dto.SaldoRequestDTO;
import com.marcosdev7.usuarios.domain.Usuario;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "usuario")
@Entity
@Table(name = "saldos")
public class Saldo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String descricao;
    private BigDecimal valor;
    @Enumerated(EnumType.STRING)
    private Mes mes;
    private Integer ano;
    @Column(name = "is_fixa", nullable = false)
    private Boolean isFixa = false;
    @Column(name = "is_recebida", nullable = false)
    private Boolean isRecebida = true;
    @Column(name = "parcela_atual")
    private Integer parcelaAtual;
    @Column(name = "total_parcelas")
    private Integer totalParcelas;
    @Column(name = "grupo_parcelamento", length = 36)
    private String grupoParcelamento;

    @Setter
    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;

    public Saldo(Long id, String descricao, BigDecimal valor, Mes mes, Integer ano) {
        this.id = id;
        this.descricao = descricao;
        this.valor = valor;
        this.mes = mes;
        this.ano = ano;
        this.isFixa = false;
        this.isRecebida = true;
    }

    public Saldo(String descricao, BigDecimal valor, Mes mes, Integer ano) {
        this.descricao = descricao;
        this.valor = valor;
        this.mes = mes;
        this.ano = ano;
        this.isFixa = false;
        this.isRecebida = true;
    }

    public Saldo(String descricao, BigDecimal valor, Mes mes, Integer ano, Boolean isFixa, Boolean isRecebida) {
        this(descricao, valor, mes, ano);
        this.isFixa = Boolean.TRUE.equals(isFixa);
        this.isRecebida = isRecebida == null || Boolean.TRUE.equals(isRecebida);
    }

    public void definirParcelamento(Integer parcelaAtual, Integer totalParcelas, String grupoParcelamento) {
        this.parcelaAtual = parcelaAtual;
        this.totalParcelas = totalParcelas;
        this.grupoParcelamento = grupoParcelamento;
    }

    public void marcarRecebida() {
        this.isRecebida = true;
    }

    public void estornarRecebimento() {
        this.isRecebida = false;
    }

    public void atualizarInformacoes(SaldoRequestDTO saldoRequestDTO) {
        if (saldoRequestDTO.descricao() != null) {this.descricao = saldoRequestDTO.descricao();}
        if (saldoRequestDTO.mes() != null) { this.mes = saldoRequestDTO.mes();}
        if (saldoRequestDTO.valor() != null) {this.valor = saldoRequestDTO.valor();}
        if (saldoRequestDTO.ano() != null) {this.ano = saldoRequestDTO.ano();}
        if (saldoRequestDTO.isFixa() != null) {this.isFixa = saldoRequestDTO.isFixa();}
        if (saldoRequestDTO.isRecebida() != null) {this.isRecebida = saldoRequestDTO.isRecebida();}
    }
}

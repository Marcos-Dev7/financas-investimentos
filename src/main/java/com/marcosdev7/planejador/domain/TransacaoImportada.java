package com.marcosdev7.planejador.domain;

import com.marcosdev7.usuarios.domain.Usuario;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "transacao_importada")
public class TransacaoImportada {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false, length = 20)
    private String origem;

    @Column(name = "external_tx_id", nullable = false, length = 120)
    private String externalTxId;

    @Column(nullable = false, length = 120)
    private String descricao;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal valor;

    @Column(nullable = false, length = 15)
    private String tipo;

    @Column(name = "data_lancamento", nullable = false)
    private LocalDate dataLancamento;

    @Column(name = "categoria_sugerida", length = 50)
    private String categoriaSugerida;

    @Column(name = "despesa_id")
    private Long despesaId;

    @Column(name = "saldo_id")
    private Long saldoId;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    public TransacaoImportada(
            Usuario usuario,
            String origem,
            String externalTxId,
            String descricao,
            BigDecimal valor,
            String tipo,
            LocalDate dataLancamento,
            String categoriaSugerida,
            Long despesaId,
            Long saldoId
    ) {
        this.usuario = usuario;
        this.origem = origem;
        this.externalTxId = externalTxId;
        this.descricao = descricao;
        this.valor = valor;
        this.tipo = tipo;
        this.dataLancamento = dataLancamento;
        this.categoriaSugerida = categoriaSugerida;
        this.despesaId = despesaId;
        this.saldoId = saldoId;
    }
}

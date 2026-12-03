package com.marcosdev7.planejador.domain;

import com.marcosdev7.financas.domain.Mes;
import com.marcosdev7.usuarios.domain.Usuario;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;

@Getter
@NoArgsConstructor
@Entity
@Table(name = "orcamento_categoria")
public class OrcamentoCategoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false, length = 50)
    private String categoria;

    @Column(name = "categoria_normalizada", nullable = false, length = 60)
    private String categoriaNormalizada;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Mes mes;

    @Column(nullable = false)
    private Integer ano;

    @Column(name = "limite_valor", nullable = false, precision = 14, scale = 2)
    private BigDecimal limiteValor;

    @Column(name = "criado_em", nullable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    public OrcamentoCategoria(Usuario usuario, String categoria, Mes mes, Integer ano, BigDecimal limiteValor) {
        this.usuario = usuario;
        this.categoria = categoria.trim();
        this.categoriaNormalizada = normalizarCategoria(categoria);
        this.mes = mes;
        this.ano = ano;
        this.limiteValor = limiteValor;
    }

    public void atualizarLimite(String categoria, BigDecimal novoLimite) {
        if (categoria != null && !categoria.isBlank()) {
            this.categoria = categoria.trim();
            this.categoriaNormalizada = normalizarCategoria(categoria);
        }
        if (novoLimite != null) {
            this.limiteValor = novoLimite;
        }
    }

    public static String normalizarCategoria(String categoria) {
        return categoria == null ? "" : categoria.trim().toLowerCase(Locale.ROOT);
    }
}

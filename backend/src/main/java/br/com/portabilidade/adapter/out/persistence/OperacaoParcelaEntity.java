package br.com.portabilidade.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Tabela {@code operacao_parcela}. {@code ativa} é derivada do status da operação (D21). */
@Entity
@Table(name = "operacao_parcela")
class OperacaoParcelaEntity {

    @EmbeddedId
    OperacaoParcelaId id;

    @MapsId("operacaoId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "operacao_id")
    OperacaoEntity operacao;

    @Column(name = "convenio_id", nullable = false, updatable = false)
    String convenioId;

    @Column(nullable = false, precision = 15, scale = 2, updatable = false)
    BigDecimal valor;

    @Column(name = "data_desconto", nullable = false, updatable = false)
    LocalDate dataDesconto;

    @Column(nullable = false)
    boolean ativa;

    protected OperacaoParcelaEntity() {
    }
}

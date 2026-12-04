package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.domain.operacao.OrigemEvento;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import br.com.portabilidade.domain.operacao.TipoEvento;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Tabela {@code operacao_evento} (V3), append-only (RNF-05): {@code @Immutable}, sem setters, campos só no
 * construtor. O Hibernate nunca gera UPDATE/DELETE; o trigger do banco garante o mesmo para qualquer outro cliente.
 */
@Entity
@Immutable
@Table(name = "operacao_evento")
class OperacaoEventoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "operacao_id", nullable = false)
    private UUID operacaoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TipoEvento tipo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_anterior")
    private StatusOperacao statusAnterior;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_novo")
    private StatusOperacao statusNovo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrigemEvento origem;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String detalhe;

    @Column(name = "ocorrido_em", nullable = false)
    private Instant ocorridoEm;

    protected OperacaoEventoEntity() {
    }

    OperacaoEventoEntity(UUID operacaoId, TipoEvento tipo, StatusOperacao statusAnterior, StatusOperacao statusNovo,
                         OrigemEvento origem, String detalhe, Instant ocorridoEm) {
        this.operacaoId = operacaoId;
        this.tipo = tipo;
        this.statusAnterior = statusAnterior;
        this.statusNovo = statusNovo;
        this.origem = origem;
        this.detalhe = detalhe;
        this.ocorridoEm = ocorridoEm;
    }

    Long id() {
        return id;
    }

    UUID operacaoId() {
        return operacaoId;
    }

    TipoEvento tipo() {
        return tipo;
    }

    StatusOperacao statusAnterior() {
        return statusAnterior;
    }

    StatusOperacao statusNovo() {
        return statusNovo;
    }

    OrigemEvento origem() {
        return origem;
    }

    String detalhe() {
        return detalhe;
    }

    Instant ocorridoEm() {
        return ocorridoEm;
    }
}

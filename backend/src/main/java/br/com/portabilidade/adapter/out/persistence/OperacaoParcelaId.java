package br.com.portabilidade.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** PK composta de {@code operacao_parcela}: (operacao_id, parcela_id). */
@Embeddable
class OperacaoParcelaId implements Serializable {

    @Column(name = "operacao_id")
    UUID operacaoId;

    @Column(name = "parcela_id")
    String parcelaId;

    protected OperacaoParcelaId() {
    }

    OperacaoParcelaId(UUID operacaoId, String parcelaId) {
        this.operacaoId = operacaoId;
        this.parcelaId = parcelaId;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof OperacaoParcelaId outro && Objects.equals(operacaoId, outro.operacaoId)
                && Objects.equals(parcelaId, outro.parcelaId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(operacaoId, parcelaId);
    }
}

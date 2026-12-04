package br.com.portabilidade.application.erro;

import java.util.Collection;
import java.util.List;

/** CA-03.4: parcela já reservada por outra operação ativa (pré-checagem ou {@code uk_parcela_ativa}). */
public final class ParcelaEmOutraOperacaoException extends NegocioException {

    private final List<String> parcelaIds;

    public ParcelaEmOutraOperacaoException(Collection<String> parcelaIds) {
        super(parcelaIds.isEmpty()
                ? "Uma das parcelas já está em outra operação ativa."
                : "Parcela(s) já em outra operação ativa: " + String.join(", ", parcelaIds.stream().sorted().toList()) + ".");
        this.parcelaIds = parcelaIds.stream().sorted().toList();
    }

    /** Ordenadas; vazia quando a corrida foi detectada pela constraint (o banco não diz qual parcela). */
    public List<String> parcelaIds() {
        return parcelaIds;
    }
}

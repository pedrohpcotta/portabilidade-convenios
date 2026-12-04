package br.com.portabilidade.application.port.out.central;

import br.com.portabilidade.domain.operacao.ContaRecebimento;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Campos de negócio do envio; o campo {@code assinatura} é calculado pelo adapter (D24). */
public record EnvioOperacao(UUID idempotencyKey, String beneficiarioId, List<String> parcelaIds,
                            String credorCessionario, ContaRecebimento conta) {

    public EnvioOperacao {
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(beneficiarioId, "beneficiarioId");
        parcelaIds = List.copyOf(parcelaIds);
        Objects.requireNonNull(credorCessionario, "credorCessionario");
        Objects.requireNonNull(conta, "conta");
    }
}

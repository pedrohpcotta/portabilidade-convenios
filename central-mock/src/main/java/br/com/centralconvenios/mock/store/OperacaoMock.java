package br.com.centralconvenios.mock.store;

import br.com.centralconvenios.mock.simulation.DecisaoOperacao;
import java.time.Instant;
import java.util.List;

/** Operação aceita pela Central. {@code status} é PENDENTE até o job aplicar a {@code decisao}. */
public record OperacaoMock(
        String protocolo,
        String idempotencyKey,
        String requestHash,
        String beneficiarioId,
        List<String> parcelas,
        String credorCessionario,
        ContaRecebimento contaRecebimento,
        Status status,
        Instant aceitaEm,
        DecisaoOperacao decisao) {

    public enum Status {
        PENDENTE, CONFIRMADA, REJEITADA
    }

    public boolean pendente() {
        return status == Status.PENDENTE;
    }

    public OperacaoMock finalizada() {
        Status finalStatus = decisao.resultado() == DecisaoOperacao.ResultadoOperacao.CONFIRMADA
                ? Status.CONFIRMADA : Status.REJEITADA;
        return new OperacaoMock(protocolo, idempotencyKey, requestHash, beneficiarioId, parcelas, credorCessionario,
                contaRecebimento, finalStatus, aceitaEm, decisao);
    }

    /** Motivo só depois de finalizada como REJEITADA (antes disso o resultado é segredo da Central). */
    public String motivoRejeicao() {
        return status == Status.REJEITADA ? decisao.motivoRejeicao() : null;
    }
}

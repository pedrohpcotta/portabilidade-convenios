package br.com.portabilidade.domain.operacao;

import java.util.List;

/** Resultado de {@link Operacao#solicitar}: o agregado novo e o evento OPERACAO_SOLICITADA (D15). */
public record OperacaoCriada(Operacao operacao, List<EventoOperacao> eventos) {

    public OperacaoCriada {
        eventos = List.copyOf(eventos);
    }
}

package br.com.portabilidade.application.port.in;

import br.com.portabilidade.domain.operacao.EventoRegistrado;
import br.com.portabilidade.domain.operacao.Operacao;
import java.util.List;

/** Operação com a trilha completa, em ordem de gravação (corpo de OperacaoResponse). */
public record OperacaoDetalhada(Operacao operacao, List<EventoRegistrado> eventos) {

    public OperacaoDetalhada {
        eventos = List.copyOf(eventos);
    }
}

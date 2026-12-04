package br.com.portabilidade.support;

import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.EventoRegistrado;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Trilha em memória (append-only) para testes unitários. */
public final class FakeEventos implements EventoRepositoryPort {

    private record Linha(long id, UUID operacaoId, EventoOperacao evento) {
    }

    private final List<Linha> linhas = new ArrayList<>();

    @Override
    public void anexar(UUID operacaoId, List<EventoOperacao> eventos) {
        eventos.forEach(e -> linhas.add(new Linha(linhas.size() + 1L, operacaoId, e)));
    }

    @Override
    public List<EventoOperacao> listarPorOperacao(UUID operacaoId) {
        return listarRegistrados(operacaoId).stream().map(EventoRegistrado::evento).toList();
    }

    @Override
    public List<EventoRegistrado> listarRegistrados(UUID operacaoId) {
        return linhas.stream().filter(l -> l.operacaoId().equals(operacaoId))
                .map(l -> new EventoRegistrado(l.id(), l.evento())).toList();
    }

    public int total() {
        return linhas.size();
    }
}

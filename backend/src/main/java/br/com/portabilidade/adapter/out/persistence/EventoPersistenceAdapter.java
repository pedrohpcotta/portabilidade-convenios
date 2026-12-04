package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.EventoRegistrado;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Trilha append-only: só INSERT e SELECT (RNF-05). */
@Component
class EventoPersistenceAdapter implements EventoRepositoryPort {

    private final OperacaoEventoJpaRepository repository;
    private final EventoMapper mapper;

    EventoPersistenceAdapter(OperacaoEventoJpaRepository repository, EventoMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    @Transactional
    public void anexar(UUID operacaoId, List<EventoOperacao> eventos) {
        repository.saveAllAndFlush(eventos.stream().map(e -> mapper.paraEntidade(operacaoId, e)).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventoOperacao> listarPorOperacao(UUID operacaoId) {
        return repository.findByOperacaoIdOrderByIdAsc(operacaoId).stream().map(mapper::paraDominio).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventoRegistrado> listarRegistrados(UUID operacaoId) {
        return repository.findByOperacaoIdOrderByIdAsc(operacaoId).stream()
                .map(e -> new EventoRegistrado(e.id(), mapper.paraDominio(e))).toList();
    }
}

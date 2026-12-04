package br.com.portabilidade.application.port.out;

import br.com.portabilidade.domain.operacao.Operacao;
import java.util.Optional;
import java.util.UUID;

/** Persistência do agregado. {@code salvar} devolve o agregado com a versão nova (lock otimista). */
public interface OperacaoRepositoryPort {

    Operacao salvar(Operacao operacao);

    Optional<Operacao> buscarPorId(UUID id);

    Optional<Operacao> buscarPorIdempotencyKey(String idempotencyKey);
}

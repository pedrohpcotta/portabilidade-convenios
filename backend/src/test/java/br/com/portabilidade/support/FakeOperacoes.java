package br.com.portabilidade.support;

import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.application.port.out.UnicidadeVioladaException;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Operações em memória para testes unitários dos casos de uso (sem concorrência nem constraints reais). */
public final class FakeOperacoes implements OperacaoRepositoryPort {

    public final Map<UUID, Operacao> porId = new LinkedHashMap<>();

    /**
     * Simula a corrida perdida: no próximo {@code salvar}, esta operação "commita antes" (entra no mapa) e o salvar
     * falha com a violação configurada, como o adapter real faria (D30).
     */
    public Operacao vencedoraDaCorrida;
    public UnicidadeVioladaException.Restricao restricaoDaCorrida;

    @Override
    public Operacao salvar(Operacao operacao) {
        if (vencedoraDaCorrida != null) {
            porId.put(vencedoraDaCorrida.id(), vencedoraDaCorrida);
            vencedoraDaCorrida = null;
            throw new UnicidadeVioladaException(restricaoDaCorrida, null);
        }
        porId.put(operacao.id(), operacao);
        return operacao;
    }

    @Override
    public Optional<Operacao> buscarPorId(UUID id) {
        return Optional.ofNullable(porId.get(id));
    }

    @Override
    public Optional<Operacao> buscarPorIdempotencyKey(String idempotencyKey) {
        return porId.values().stream().filter(o -> o.dados().idempotencyKey().equals(idempotencyKey)).findFirst();
    }

    @Override
    public List<Operacao> buscarVencidasParaProcessar(StatusOperacao status, Instant agora, int limite) {
        throw new UnsupportedOperationException("workers são da Fase 5");
    }

    @Override
    public Optional<Operacao> buscarPorIdParaAtualizar(UUID id) {
        return buscarPorId(id);
    }

    @Override
    public Set<String> parcelasReservadas(Collection<String> parcelaIds) {
        return porId.values().stream()
                .filter(o -> o.status().reservaParcelas())
                .flatMap(o -> o.parcelaIds().stream())
                .filter(parcelaIds::contains)
                .collect(Collectors.toSet());
    }
}

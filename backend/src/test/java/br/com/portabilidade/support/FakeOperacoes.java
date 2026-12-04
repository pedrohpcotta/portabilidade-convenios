package br.com.portabilidade.support;

import br.com.portabilidade.application.port.in.FiltroOperacoes;
import br.com.portabilidade.application.port.in.Pagina;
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
    public Optional<Operacao> reivindicarProximaVencida(StatusOperacao status, Instant agora,
                                                        Optional<UUID> somenteId, Set<UUID> ignorar) {
        return porId.values().stream()
                .filter(o -> o.status() == status)
                .filter(o -> !o.dados().proximaTentativaEm().isAfter(agora))
                .filter(o -> somenteId.map(id -> id.equals(o.id())).orElse(true))
                .filter(o -> !ignorar.contains(o.id()))
                .min(java.util.Comparator.comparing((Operacao o) -> o.dados().proximaTentativaEm()))
                .map(o -> Operacao.reconstituir(o.dados()));
    }

    @Override
    public Pagina<Operacao> listar(FiltroOperacoes filtro, int pagina, int tamanho) {
        List<Operacao> filtradas = porId.values().stream()
                .filter(o -> filtro.beneficiarioId() == null || filtro.beneficiarioId().equals(o.dados().beneficiarioId()))
                .filter(o -> filtro.status().isEmpty() || filtro.status().contains(o.status()))
                .sorted(java.util.Comparator.comparing((Operacao o) -> o.dados().criadaEm()).reversed())
                .toList();
        List<Operacao> pag = filtradas.stream().skip((long) pagina * tamanho).limit(tamanho).toList();
        return new Pagina<>(pag, pagina, tamanho, filtradas.size(), (filtradas.size() + tamanho - 1) / tamanho);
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

package br.com.centralconvenios.mock.store;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** Autorizações em memória, idempotentes por chave natural (beneficiário, convênio). */
@Component
public class AutorizacaoStore {

    private record Chave(String beneficiarioId, String convenioId) {
    }

    private final Map<Chave, Autorizacao> autorizacoes = new ConcurrentHashMap<>();
    private final Clock clock;

    public AutorizacaoStore(Clock clock) {
        this.clock = clock;
    }

    /** Devolve a autorização existente ou cria uma nova, de forma atômica. */
    public Autorizacao registrar(String beneficiarioId, String convenioId) {
        return autorizacoes.computeIfAbsent(new Chave(beneficiarioId, convenioId),
                chave -> new Autorizacao("AUT-" + UUID.randomUUID(), beneficiarioId, convenioId, clock.instant()));
    }

    public List<String> convenioIdsAutorizados(String beneficiarioId) {
        return autorizacoes.keySet().stream()
                .filter(chave -> chave.beneficiarioId().equals(beneficiarioId))
                .map(Chave::convenioId)
                .sorted()
                .toList();
    }

    public boolean possuiAutorizacao(String beneficiarioId) {
        return autorizacoes.keySet().stream().anyMatch(chave -> chave.beneficiarioId().equals(beneficiarioId));
    }

    public void limpar() {
        autorizacoes.clear();
    }
}

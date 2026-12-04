package br.com.centralconvenios.mock.store;

import br.com.centralconvenios.mock.agenda.AgendaGenerator;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Agendas em memória. Cada (beneficiário, convênio) é gerado uma única vez e mantido até o reset,
 * porque as mudanças de status das parcelas precisam persistir (04).
 */
@Component
public class AgendaStore {

    private record Chave(String beneficiarioId, String convenioId) {
    }

    private final Map<Chave, List<String>> geradas = new ConcurrentHashMap<>();
    private final Map<String, ParcelaMock> parcelas = new ConcurrentHashMap<>();
    private final AgendaGenerator generator;
    private final Clock clock;

    public AgendaStore(AgendaGenerator generator, Clock clock) {
        this.generator = generator;
        this.clock = clock;
    }

    /** Parcelas atuais dos convênios informados, ordenadas por data de desconto. */
    public List<ParcelaMock> agenda(String beneficiarioId, Collection<String> convenioIds) {
        return convenioIds.stream()
                .flatMap(convenioId -> idsDe(beneficiarioId, convenioId).stream())
                .map(parcelas::get)
                .sorted(Comparator.comparing(ParcelaMock::dataDesconto).thenComparing(ParcelaMock::parcelaId))
                .toList();
    }

    public Optional<ParcelaMock> buscar(String parcelaId) {
        return Optional.ofNullable(parcelas.get(parcelaId));
    }

    /** Substitui a parcela (mudança de status). Chamado sob o lock do {@code OperacaoStore}. */
    public void atualizar(ParcelaMock parcela) {
        parcelas.put(parcela.parcelaId(), parcela);
    }

    public void limpar() {
        geradas.clear();
        parcelas.clear();
    }

    private List<String> idsDe(String beneficiarioId, String convenioId) {
        return geradas.computeIfAbsent(new Chave(beneficiarioId, convenioId), chave -> {
            List<ParcelaMock> novas = generator.gerar(beneficiarioId, convenioId, LocalDate.now(clock));
            novas.forEach(p -> parcelas.put(p.parcelaId(), p));
            return novas.stream().map(ParcelaMock::parcelaId).toList();
        });
    }
}

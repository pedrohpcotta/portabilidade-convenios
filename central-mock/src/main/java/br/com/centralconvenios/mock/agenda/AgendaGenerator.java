package br.com.centralconvenios.mock.agenda;

import br.com.centralconvenios.mock.store.ParcelaMock;
import br.com.centralconvenios.mock.store.StatusParcela;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Agenda determinística (04 §Geração da agenda): {@code Random(seed = hash(beneficiarioId + convenioId))}.
 * Usa {@link java.util.Random} de propósito, porque o algoritmo precisa ser fixo para a agenda ser reprodutível.
 * O sorteio de falhas da simulação usa outro {@code RandomGenerator}, injetável.
 */
@Component
public class AgendaGenerator {

    static final int MIN_PARCELAS = 6;
    static final int MAX_PARCELAS = 12;
    static final int MIN_CENTAVOS = 12_000;
    static final int MAX_CENTAVOS = 90_000;
    static final double PROPORCAO_EM_PORTABILIDADE = 0.15;
    static final List<String> CREDORES = List.of("BANCO-ALFA", "FINANCEIRA-BETA");

    /** Parcelas mensais a partir do dia 5 do mês seguinte a {@code hoje} (data em America/Sao_Paulo). */
    public List<ParcelaMock> gerar(String beneficiarioId, String convenioId, LocalDate hoje) {
        Random random = new Random((beneficiarioId + convenioId).hashCode());
        int quantidade = MIN_PARCELAS + random.nextInt(MAX_PARCELAS - MIN_PARCELAS + 1);
        LocalDate primeira = hoje.plusMonths(1).withDayOfMonth(5);

        List<ParcelaMock> parcelas = new ArrayList<>(quantidade);
        for (int n = 1; n <= quantidade; n++) {
            int centavos = MIN_CENTAVOS + random.nextInt(MAX_CENTAVOS - MIN_CENTAVOS + 1);
            boolean emPortabilidade = random.nextDouble() < PROPORCAO_EM_PORTABILIDADE;
            String credor = CREDORES.get(random.nextInt(CREDORES.size()));
            parcelas.add(new ParcelaMock(
                    parcelaId(beneficiarioId, convenioId, n),
                    beneficiarioId,
                    convenioId,
                    BigDecimal.valueOf(centavos, 2),
                    primeira.plusMonths(n - 1L),
                    emPortabilidade ? StatusParcela.EM_PORTABILIDADE : StatusParcela.ABERTA,
                    credor));
        }
        return List.copyOf(parcelas);
    }

    /** Determinístico e único globalmente (D13); o backend tem {@code uk_parcela_ativa} sobre o id. */
    static String parcelaId(String beneficiarioId, String convenioId, int n) {
        String semente = beneficiarioId + "|" + convenioId + "|" + n;
        return "PAR-" + UUID.nameUUIDFromBytes(semente.getBytes(StandardCharsets.UTF_8));
    }
}

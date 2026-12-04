package br.com.portabilidade.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * I-23 — invariante de auditoria (RNF-05), verificada direto no banco: a trilha começa em OPERACAO_SOLICITADA
 * (statusAnterior nulo só aí), forma uma cadeia contínua (anterior de cada evento = novo do evento anterior) e
 * termina no status persistido da operação. Ou seja: todo status persistido tem um evento correspondente.
 * Reusada ao fim de I-16, I-17 e I-19.
 */
public final class InvarianteAuditoria {

    private InvarianteAuditoria() {
    }

    public static List<Map<String, Object>> verificar(JdbcTemplate jdbc, UUID operacaoId) {
        List<Map<String, Object>> trilha = jdbc.queryForList(
                "select tipo, status_anterior, status_novo from operacao_evento where operacao_id = ? order by id",
                operacaoId);
        String statusPersistido = jdbc.queryForObject("select status from operacao where id = ?", String.class,
                operacaoId);

        assertThat(trilha).as("trilha da operação %s", operacaoId).isNotEmpty();
        Map<String, Object> primeiro = trilha.getFirst();
        assertThat(primeiro.get("tipo")).isEqualTo("OPERACAO_SOLICITADA");
        assertThat(primeiro.get("status_anterior")).isNull();
        assertThat(primeiro.get("status_novo")).isEqualTo("SOLICITADA");
        for (int i = 1; i < trilha.size(); i++) {
            Map<String, Object> evento = trilha.get(i);
            assertThat(evento.get("status_anterior"))
                    .as("evento %d (%s): statusAnterior deve ser o statusNovo do anterior", i, evento.get("tipo"))
                    .isEqualTo(trilha.get(i - 1).get("status_novo"));
        }
        assertThat(trilha.getLast().get("status_novo")).as("status persistido sem evento correspondente")
                .isEqualTo(statusPersistido);
        return trilha;
    }
}

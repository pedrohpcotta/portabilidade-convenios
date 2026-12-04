package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.TestcontainersConfiguration;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import br.com.portabilidade.domain.operacao.LimitesConsulta;
import br.com.portabilidade.domain.operacao.LimitesEnvio;
import br.com.portabilidade.domain.operacao.OperacaoCriada;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Base dos testes de persistência: Postgres 16 real (Testcontainers), cada passo na própria transação
 * (nada de @Transactional no teste, para enxergar commits, locks e constraints de verdade) e banco limpo por teste.
 * O TRUNCATE não dispara o trigger append-only (que é FOR EACH ROW em UPDATE/DELETE).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
abstract class PersistenciaTestBase {

    static final Instant T0 = Instant.parse("2026-12-03T22:00:00Z");
    static final Instant T1 = T0.plusSeconds(10);
    static final LimitesConsulta LIMITES_CONSULTA = new LimitesConsulta(30, Duration.ofMinutes(10));
    static final LimitesEnvio LIMITES_ENVIO = new LimitesEnvio(6);
    static final ContaRecebimento CONTA = new ContaRecebimento("341", "1234", "56789-0");

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected TransactionTemplate tx;

    @BeforeEach
    void limparBanco() {
        jdbc.execute("truncate operacao_evento, operacao_parcela, carteira_recebivel, operacao, autorizacao cascade");
    }

    static ParcelaOperacao parcela(String id) {
        return new ParcelaOperacao(id, "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-01-05"));
    }

    static OperacaoCriada solicitar(String... parcelaIds) {
        List<ParcelaOperacao> parcelas = Arrays.stream(parcelaIds).map(PersistenciaTestBase::parcela).toList();
        return Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "a".repeat(64), "12345678900",
                parcelas, "NOVA-CREDORA-SA", CONTA, T0);
    }
}

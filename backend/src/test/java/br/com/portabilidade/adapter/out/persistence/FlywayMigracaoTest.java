package br.com.portabilidade.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** T2.3 — schema V1–V4 da spec 03 aplicado num Postgres 16 real. */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class FlywayMigracaoTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void deveAplicarAsMigracoesEmOrdem() {
        List<String> versoes = jdbc.queryForList(
                "select version from flyway_schema_history where success order by installed_rank", String.class);

        assertThat(versoes).containsExactly("1", "2", "3", "4", "5");
    }

    @Test
    void deveCriarAsTabelasDaSpec() {
        List<String> tabelas = jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema = 'public' "
                        + "and table_name <> 'flyway_schema_history' order by table_name", String.class);

        assertThat(tabelas).containsExactly("autorizacao", "carteira_recebivel", "operacao", "operacao_evento",
                "operacao_parcela");
    }

    @Test
    void deveCriarOTriggerAppendOnlyNaTrilha() {
        Integer triggers = jdbc.queryForObject(
                "select count(*) from pg_trigger where tgname = 'trg_evento_append_only' "
                        + "and tgrelid = 'operacao_evento'::regclass", Integer.class);

        assertThat(triggers).isEqualTo(1);
    }

    @Test
    void deveCriarOIndiceUnicoParcialDeParcelaAtiva() {
        String definicao = jdbc.queryForObject(
                "select indexdef from pg_indexes where indexname = 'uk_parcela_ativa'", String.class);

        assertThat(definicao).contains("UNIQUE").contains("(parcela_id)").contains("WHERE ativa");
    }

    /** D31: a aplicação identifica a violação pelo nome (D30); nomes gerados pelo Postgres não podem sobrar. */
    @Test
    void deveNomearAsConstraintsDeUnicidade() {
        List<String> constraints = jdbc.queryForList("""
                select conrelid::regclass || '.' || conname from pg_constraint
                 where contype = 'u' and connamespace = 'public'::regnamespace order by 1""", String.class);

        assertThat(constraints).containsExactlyInAnyOrder(
                "autorizacao.uk_autorizacao",
                "operacao.uk_operacao_idempotency_key",
                "operacao.uk_operacao_protocolo",
                "carteira_recebivel.uk_carteira_parcela");
    }

    @Test
    void deveCriarOsIndicesDosWorkersEDaTrilha() {
        List<String> indices = jdbc.queryForList(
                "select indexname from pg_indexes where schemaname = 'public' order by indexname", String.class);

        assertThat(indices).contains("ix_operacao_worker", "ix_operacao_beneficiario", "ix_evento_operacao",
                "uk_autorizacao");
    }
}

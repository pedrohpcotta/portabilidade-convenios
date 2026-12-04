package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.application.port.out.UnicidadeVioladaException;
import br.com.portabilidade.application.port.out.UnicidadeVioladaException.Restricao;
import java.util.Map;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Identifica a constraint violada pelo NOME (D30) e traduz para {@link UnicidadeVioladaException}. O nome vem do
 * Hibernate, que no dialeto Postgres o extrai da mensagem do servidor (vale também para índice único, como
 * {@code uk_parcela_ativa}). Constraint fora do mapa: devolve vazio e quem chamou relança a exceção original.
 */
final class ViolacaoDeUnicidade {

    static final Map<String, Restricao> RESTRICOES = Map.of(
            "uk_operacao_idempotency_key", Restricao.IDEMPOTENCY_KEY,
            "uk_parcela_ativa", Restricao.PARCELA_ATIVA,
            "uk_autorizacao", Restricao.AUTORIZACAO);

    private ViolacaoDeUnicidade() {
    }

    static Optional<UnicidadeVioladaException> traduzir(DataIntegrityViolationException e) {
        return nomeDaConstraint(e).map(RESTRICOES::get).map(r -> new UnicidadeVioladaException(r, e));
    }

    static Optional<String> nomeDaConstraint(Throwable e) {
        for (Throwable t = e; t != null && t.getCause() != t; t = t.getCause()) {
            if (t instanceof ConstraintViolationException cve && cve.getConstraintName() != null) {
                return Optional.of(cve.getConstraintName());
            }
        }
        return Optional.empty();
    }
}

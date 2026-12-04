package br.com.portabilidade.application.port.in;

import br.com.portabilidade.application.erro.IdempotencyKeyObrigatoriaException;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * RF-03 / RNF-02: cria a operação em SOLICITADA (sem chamar o envio da Central) ou devolve a existente para a mesma
 * {@code Idempotency-Key} com o mesmo conteúdo (replay).
 */
public interface IniciarPortabilidade {

    ResultadoSolicitacao solicitar(SolicitacaoPortabilidade solicitacao);

    /**
     * {@code Idempotency-Key} no formato canônico (minúsculas). Ausente, em branco ou fora do formato UUID canônico
     * → {@link IdempotencyKeyObrigatoriaException} (CA-03.1, D34).
     */
    static String normalizarChave(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IdempotencyKeyObrigatoriaException("ausente");
        }
        if (!UUID_CANONICO.matcher(idempotencyKey).matches()) {
            throw new IdempotencyKeyObrigatoriaException("não é um UUID");
        }
        return idempotencyKey.toLowerCase(Locale.ROOT);
    }

    Pattern UUID_CANONICO = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** {@code parcelas} e {@code idempotencyKey} chegam crus do cliente e são validados no caso de uso (D33, D34). */
    record SolicitacaoPortabilidade(String idempotencyKey, String beneficiarioId, List<String> parcelas,
                                    ContaRecebimento contaRecebimento) {
    }

    /** {@code replay = true}: a operação já existia (200 + {@code Idempotent-Replayed}). */
    record ResultadoSolicitacao(OperacaoDetalhada operacao, boolean replay) {
    }
}

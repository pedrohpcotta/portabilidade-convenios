package br.com.portabilidade.application.port.in;

import java.util.UUID;

/** CA-04.4: reenvio manual de uma operação em {@code FALHA_ENVIO}, com a mesma Idempotency-Key na Central. */
public interface ReenviarOperacao {

    /** 404 se não existe; 409 ({@code TransicaoInvalidaException}) se não está em {@code FALHA_ENVIO} (D50). */
    OperacaoDetalhada reenviar(UUID operacaoId);
}

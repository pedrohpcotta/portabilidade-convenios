package br.com.portabilidade.application.port.in;

import java.util.UUID;

/** CA-04.5: nova rodada de consultas para uma operação {@code EXPIRADA}. */
public interface ReconsultarOperacao {

    /** 404 se não existe; 409 ({@code TransicaoInvalidaException}) se não está em {@code EXPIRADA} (D50). */
    OperacaoDetalhada reconsultar(UUID operacaoId);
}

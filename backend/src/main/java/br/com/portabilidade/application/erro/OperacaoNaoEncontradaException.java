package br.com.portabilidade.application.erro;

import java.util.UUID;

public final class OperacaoNaoEncontradaException extends NegocioException {

    public OperacaoNaoEncontradaException(UUID id) {
        super("Operação " + id + " não encontrada.");
    }
}

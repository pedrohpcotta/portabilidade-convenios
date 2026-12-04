package br.com.portabilidade.application.erro;

/**
 * Regra de negócio violada num caso de uso. Sealed: o adapter web traduz com um {@code switch} exaustivo, então uma
 * subclasse nova sem código HTTP não compila. A mensagem é o {@code detail} mostrado ao usuário: nunca leva dados
 * bancários nem identificadores pessoais.
 */
public abstract sealed class NegocioException extends RuntimeException
        permits AceiteTermoObrigatorioException, DadosInvalidosException, IdempotencyKeyObrigatoriaException,
        AutorizacaoAusenteException, OperacaoNaoEncontradaException, ParcelaEmOutraOperacaoException,
        IdempotencyKeyReutilizadaException, ParcelaInelegivelException, ParcelasInvalidasException {

    protected NegocioException(String mensagem) {
        super(mensagem);
    }
}

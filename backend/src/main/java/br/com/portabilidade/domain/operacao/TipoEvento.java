package br.com.portabilidade.domain.operacao;

/** Tipos de evento da trilha, com a origem definida pela tabela de 03 §Eventos. */
public enum TipoEvento {
    OPERACAO_SOLICITADA(OrigemEvento.USUARIO),
    REQUISICAO_DUPLICADA_IGNORADA(OrigemEvento.USUARIO),
    ENVIO_TENTATIVA_FALHOU(OrigemEvento.SISTEMA),
    ENVIO_ACEITO(OrigemEvento.CENTRAL),
    ENVIO_FALHOU_DEFINITIVO(OrigemEvento.SISTEMA),
    CONSULTA_FALHOU(OrigemEvento.SISTEMA),
    OPERACAO_CONFIRMADA(OrigemEvento.CENTRAL),
    OPERACAO_REJEITADA(OrigemEvento.CENTRAL),
    CONTA_RECEBIMENTO_ATUALIZADA(OrigemEvento.SISTEMA),
    OPERACAO_EXPIRADA(OrigemEvento.SISTEMA),
    REENVIO_SOLICITADO(OrigemEvento.USUARIO),
    RECONSULTA_SOLICITADA(OrigemEvento.USUARIO);

    private final OrigemEvento origem;

    TipoEvento(OrigemEvento origem) {
        this.origem = origem;
    }

    public OrigemEvento origem() {
        return origem;
    }
}

package br.com.portabilidade.adapter.in.web;

import java.net.URI;
import java.util.Locale;
import org.springframework.http.HttpStatus;

/**
 * Catálogo de códigos de erro da API (05 §Catálogo). {@code ErrorCodeCatalogoTest} confere este enum contra a tabela
 * da spec nos dois sentidos, com o status HTTP de cada código.
 */
public enum ErrorCode {
    VALIDACAO(HttpStatus.BAD_REQUEST, "Dados inválidos"),
    ACEITE_TERMO_OBRIGATORIO(HttpStatus.BAD_REQUEST, "Aceite do termo obrigatório"),
    IDEMPOTENCY_KEY_OBRIGATORIA(HttpStatus.BAD_REQUEST, "Idempotency-Key obrigatória"),
    AUTORIZACAO_AUSENTE(HttpStatus.FORBIDDEN, "Autorização ausente"),
    OPERACAO_NAO_ENCONTRADA(HttpStatus.NOT_FOUND, "Operação não encontrada"),
    PARCELA_EM_OUTRA_OPERACAO(HttpStatus.CONFLICT, "Parcela em outra operação"),
    ACAO_NAO_PERMITIDA(HttpStatus.CONFLICT, "Ação não permitida"),
    IDEMPOTENCY_KEY_REUTILIZADA(HttpStatus.UNPROCESSABLE_ENTITY, "Idempotency-Key reutilizada"),
    PARCELA_INELEGIVEL(HttpStatus.UNPROCESSABLE_ENTITY, "Parcela inelegível"),
    PARCELAS_VAZIAS(HttpStatus.UNPROCESSABLE_ENTITY, "Nenhuma parcela selecionada"),
    PARCELA_DUPLICADA(HttpStatus.UNPROCESSABLE_ENTITY, "Parcela duplicada"),
    CENTRAL_RESPOSTA_INVALIDA(HttpStatus.BAD_GATEWAY, "Resposta inválida da Central de Convênios"),
    CENTRAL_INDISPONIVEL(HttpStatus.SERVICE_UNAVAILABLE, "Central de Convênios indisponível"),
    CENTRAL_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "Central de Convênios não respondeu a tempo"),
    ERRO_INTERNO(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno");

    private static final String BASE_TYPE = "https://portabilidade.local/erros/";

    private final HttpStatus status;
    private final String titulo;

    ErrorCode(HttpStatus status, String titulo) {
        this.status = status;
        this.titulo = titulo;
    }

    public HttpStatus status() {
        return status;
    }

    public String titulo() {
        return titulo;
    }

    /** {@code https://portabilidade.local/erros/<code-em-kebab-case>}. */
    public URI type() {
        return URI.create(BASE_TYPE + name().toLowerCase(Locale.ROOT).replace('_', '-'));
    }
}

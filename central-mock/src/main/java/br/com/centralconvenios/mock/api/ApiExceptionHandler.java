package br.com.centralconvenios.mock.api;

import br.com.centralconvenios.mock.security.HmacHeaders;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Traduz toda exceção para {@code {codigo, mensagem}} (04, D8). Nada escapa para o dispatch {@code /error},
 * que ficaria fora do {@code HmacResponseSigningFilter} e sairia sem assinatura.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(CentralException.class)
    ResponseEntity<ErroResponse> negocio(CentralException e) {
        return erro(e.status(), e.codigo(), e.getMessage());
    }

    /** Falha simulada: 200 com JSON truncado. A resposta é assinada normalmente; o corpo é que não serve. */
    @ExceptionHandler(RespostaMalformadaException.class)
    ResponseEntity<String> respostaMalformada(RespostaMalformadaException e) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body("{\"protocolo\":\"PROT-");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErroResponse> validacao(MethodArgumentNotValidException e) {
        String detalhes = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining("; "));
        return erro(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", detalhes);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErroResponse> validacaoParametro(HandlerMethodValidationException e) {
        return erro(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", "Parâmetros inválidos.");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErroResponse> corpoIlegivel(HttpMessageNotReadableException e) {
        return erro(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", "Corpo da requisição ausente ou malformado.");
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ErroResponse> headerAusente(MissingRequestHeaderException e) {
        if (HmacHeaders.IDEMPOTENCY_KEY.equalsIgnoreCase(e.getHeaderName())) {
            return erro(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_OBRIGATORIA", "Header Idempotency-Key é obrigatório.");
        }
        return erro(HttpStatus.BAD_REQUEST, "DADOS_INVALIDOS", "Header obrigatório ausente: " + e.getHeaderName());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ErroResponse> rotaInexistente(NoResourceFoundException e) {
        return erro(HttpStatus.NOT_FOUND, "RECURSO_NAO_ENCONTRADO", "Recurso não encontrado.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErroResponse> inesperado(Exception e) {
        if (e instanceof ErrorResponse doFramework && doFramework.getStatusCode().is4xxClientError()) {
            // Demais exceções do Spring MVC com status próprio (405, 406, 415...): mantém o status.
            HttpStatusCode status = doFramework.getStatusCode();
            String codigo = status.value() == 404 || status.value() == 405
                    ? "RECURSO_NAO_ENCONTRADO" : "DADOS_INVALIDOS";
            return ResponseEntity.status(status).body(new ErroResponse(codigo, e.getMessage()));
        }
        log.error("Erro inesperado no central-mock", e);
        return erro(HttpStatus.INTERNAL_SERVER_ERROR, "ERRO_INTERNO", "Erro inesperado na Central.");
    }

    private static ResponseEntity<ErroResponse> erro(HttpStatus status, String codigo, String mensagem) {
        return ResponseEntity.status(status).body(new ErroResponse(codigo, mensagem));
    }
}

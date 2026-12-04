package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.application.erro.AceiteTermoObrigatorioException;
import br.com.portabilidade.application.erro.AutorizacaoAusenteException;
import br.com.portabilidade.application.erro.DadosInvalidosException;
import br.com.portabilidade.application.erro.IdempotencyKeyObrigatoriaException;
import br.com.portabilidade.application.erro.IdempotencyKeyReutilizadaException;
import br.com.portabilidade.application.erro.NegocioException;
import br.com.portabilidade.application.erro.OperacaoNaoEncontradaException;
import br.com.portabilidade.application.erro.ParcelaEmOutraOperacaoException;
import br.com.portabilidade.application.erro.ParcelaInelegivelException;
import br.com.portabilidade.application.erro.ParcelasInvalidasException;
import br.com.portabilidade.application.port.out.central.CentralErroClienteException;
import br.com.portabilidade.application.port.out.central.CentralIndisponivelException;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.CentralRejeicaoException;
import br.com.portabilidade.application.port.out.central.CentralRespostaInvalidaException;
import br.com.portabilidade.application.port.out.central.CentralTimeoutException;
import br.com.portabilidade.domain.operacao.ContaRecebimentoInvalidaException;
import br.com.portabilidade.domain.operacao.TransicaoInvalidaException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.Nullable;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Traduz exceções para ProblemDetail (RFC 9457, 05 §Erros) com {@code code} do {@link ErrorCode} e
 * {@code correlationId}. {@code errors} só em {@code VALIDACAO}, sem o valor rejeitado (pode ser dado bancário).
 * Erros do próprio Spring MVC fora do catálogo (rota inexistente, método não suportado) mantêm o ProblemDetail padrão,
 * acrescido do {@code correlationId} (D40).
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ---- negócio ----------------------------------------------------------------------------------------------

    @ExceptionHandler(NegocioException.class)
    ResponseEntity<ProblemDetail> negocio(NegocioException ex, HttpServletRequest request) {
        ProblemDetail pd = switch (ex) {
            case AceiteTermoObrigatorioException e -> problema(ErrorCode.ACEITE_TERMO_OBRIGATORIO, e.getMessage(), request);
            case DadosInvalidosException e -> validacao(e.getMessage(),
                    List.of(erroDeCampo(e.campo(), e.mensagemCampo())), request);
            case IdempotencyKeyObrigatoriaException e ->
                    problema(ErrorCode.IDEMPOTENCY_KEY_OBRIGATORIA, e.getMessage(), request);
            case AutorizacaoAusenteException e -> problema(ErrorCode.AUTORIZACAO_AUSENTE, e.getMessage(), request);
            case OperacaoNaoEncontradaException e ->
                    problema(ErrorCode.OPERACAO_NAO_ENCONTRADA, e.getMessage(), request);
            case ParcelaEmOutraOperacaoException e -> {
                ProblemDetail p = problema(ErrorCode.PARCELA_EM_OUTRA_OPERACAO, e.getMessage(), request);
                p.setProperty("parcelas", e.parcelaIds());
                yield p;
            }
            case IdempotencyKeyReutilizadaException e ->
                    problema(ErrorCode.IDEMPOTENCY_KEY_REUTILIZADA, e.getMessage(), request);
            case ParcelaInelegivelException e -> {
                ProblemDetail p = problema(ErrorCode.PARCELA_INELEGIVEL, e.getMessage(), request);
                p.setProperty("parcelaId", e.parcelaId());
                p.setProperty("motivo", e.motivo());
                yield p;
            }
            case ParcelasInvalidasException e -> problema(switch (e.problema()) {
                case VAZIAS -> ErrorCode.PARCELAS_VAZIAS;
                case DUPLICADA -> ErrorCode.PARCELA_DUPLICADA;
            }, e.getMessage(), request);
        };
        log.info("Requisição recusada: {} {}", pd.getProperties().get("code"), ex.getMessage());
        return resposta(pd);
    }

    @ExceptionHandler(TransicaoInvalidaException.class)
    ResponseEntity<ProblemDetail> transicaoInvalida(TransicaoInvalidaException ex, HttpServletRequest request) {
        log.info("Ação recusada: {}", ex.getMessage());
        return resposta(problema(ErrorCode.ACAO_NAO_PERMITIDA,
                "A ação não é permitida no status atual da operação (" + ex.statusAtual() + ").", request));
    }

    @ExceptionHandler(ContaRecebimentoInvalidaException.class)
    ResponseEntity<ProblemDetail> contaInvalida(ContaRecebimentoInvalidaException ex, HttpServletRequest request) {
        log.info("Conta de recebimento inválida: campo {}", ex.campo());
        return resposta(validacao("Conta de recebimento inválida.",
                List.of(erroDeCampo("contaRecebimento." + ex.campo(), ex.regra())), request));
    }

    /** Validação manual do corpo (OperacaoController, D33): mesmo formato do Bean Validation automático. */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> violacoes(ConstraintViolationException ex, HttpServletRequest request) {
        List<Map<String, String>> erros = ex.getConstraintViolations().stream()
                .map(v -> erroDeCampo(v.getPropertyPath().toString(), v.getMessage()))
                .sorted(Comparator.comparing((Map<String, String> e) -> e.get("field")))
                .toList();
        log.info("Corpo inválido: campos {}", erros.stream().map(e -> e.get("field")).toList());
        return resposta(validacao("Um ou mais campos são inválidos.", erros, request));
    }

    // ---- Central (06 §4) --------------------------------------------------------------------------------------

    @ExceptionHandler(CentralIntegracaoException.class)
    ResponseEntity<ProblemDetail> central(CentralIntegracaoException ex, HttpServletRequest request) {
        ProblemDetail pd = switch (ex) {
            case CentralIndisponivelException e -> {
                log.warn("Central indisponível: {}", e.getMessage());
                yield problema(ErrorCode.CENTRAL_INDISPONIVEL,
                        "A Central não respondeu. Tente novamente em instantes.", request);
            }
            case CentralTimeoutException e -> {
                log.warn("Central não respondeu a tempo: {}", e.getMessage());
                yield problema(ErrorCode.CENTRAL_TIMEOUT,
                        "A Central demorou demais para responder. Tente novamente em instantes.", request);
            }
            case CentralRespostaInvalidaException e -> {
                log.warn("Resposta inválida da Central: {}", e.getMessage());
                yield problema(ErrorCode.CENTRAL_RESPOSTA_INVALIDA,
                        "A Central respondeu de forma inesperada. Tente novamente em instantes.", request);
            }
            case CentralErroClienteException e -> {
                log.error("Central recusou a requisição do backend (bug ou configuração): {}", e.getMessage());
                yield problema(ErrorCode.CENTRAL_RESPOSTA_INVALIDA,
                        "Falha na comunicação com a Central. Tente novamente mais tarde.", request);
            }
            case CentralRejeicaoException e when "AUTORIZACAO_NAO_ENCONTRADA".equals(e.codigo()) -> {
                log.info("Central sem autorização para o beneficiário: {}", e.getMessage());
                yield problema(ErrorCode.AUTORIZACAO_AUSENTE,
                        "A Central não encontrou autorização (opt-in) para o beneficiário.", request);
            }
            case CentralRejeicaoException e -> {
                log.error("Rejeição inesperada da Central numa chamada síncrona: {}", e.getMessage());
                yield problema(ErrorCode.CENTRAL_RESPOSTA_INVALIDA,
                        "A Central respondeu de forma inesperada. Tente novamente mais tarde.", request);
            }
        };
        return resposta(pd);
    }

    // ---- inesperado -------------------------------------------------------------------------------------------

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> inesperado(Exception ex, HttpServletRequest request) {
        log.error("Erro inesperado em {} {}", request.getMethod(), request.getRequestURI(), ex);
        return resposta(problema(ErrorCode.ERRO_INTERNO,
                "Ocorreu um erro inesperado. Informe o correlationId ao suporte.", request));
    }

    // ---- erros do Spring MVC que viram VALIDACAO --------------------------------------------------------------

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        List<Map<String, String>> erros = ex.getBindingResult().getFieldErrors().stream()
                .sorted(Comparator.comparing(FieldError::getField))
                .map(f -> erroDeCampo(f.getField(), f.getDefaultMessage()))
                .toList();
        log.info("Corpo inválido: campos {}", erros.stream().map(e -> e.get("field")).toList());
        return comoObjeto(validacao("Um ou mais campos são inválidos.", erros, servlet(request)));
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
                                                                            HttpHeaders headers,
                                                                            HttpStatusCode status,
                                                                            WebRequest request) {
        List<Map<String, String>> erros = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream()
                        .map(e -> erroDeCampo(nomeDoParametro(r.getMethodParameter().getParameterName(),
                                r.getMethodParameter()), e.getDefaultMessage())))
                .toList();
        return comoObjeto(validacao("Um ou mais parâmetros são inválidos.", erros, servlet(request)));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        return comoObjeto(validacao("O corpo da requisição está ausente ou não é um JSON válido.", List.of(),
                servlet(request)));
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
                                                        HttpStatusCode status, WebRequest request) {
        String campo = ex instanceof MethodArgumentTypeMismatchException m ? m.getName() : ex.getPropertyName();
        return comoObjeto(validacao("Parâmetro com formato inválido.",
                List.of(erroDeCampo(campo, "formato inválido")), servlet(request)));
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException ex,
                                                                          HttpHeaders headers,
                                                                          HttpStatusCode status,
                                                                          WebRequest request) {
        return comoObjeto(validacao("Parâmetro obrigatório ausente.",
                List.of(erroDeCampo(ex.getParameterName(), "obrigatório")), servlet(request)));
    }

    @Override
    protected ResponseEntity<Object> handleServletRequestBindingException(ServletRequestBindingException ex,
                                                                          HttpHeaders headers,
                                                                          HttpStatusCode status,
                                                                          WebRequest request) {
        List<Map<String, String>> erros = ex instanceof MissingRequestHeaderException h
                ? List.of(erroDeCampo(h.getHeaderName(), "obrigatório"))
                : List.of();
        return comoObjeto(validacao("Requisição incompleta.", erros, servlet(request)));
    }

    /** Demais erros do Spring MVC (404 de rota, 405...): ProblemDetail padrão + correlationId (D40). */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, @Nullable Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> r = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (r != null && r.getBody() instanceof ProblemDetail pd) {
            pd.setProperty("correlationId", MDC.get(CorrelationIdFilter.MDC_KEY));
            if (pd.getInstance() == null) {
                pd.setInstance(URI.create(servlet(request).getRequestURI()));
            }
        }
        return r;
    }

    // ---- montagem ---------------------------------------------------------------------------------------------

    static ProblemDetail problema(ErrorCode code, String detail, HttpServletRequest request) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(code.status(), detail);
        pd.setType(code.type());
        pd.setTitle(code.titulo());
        pd.setInstance(URI.create(request.getRequestURI()));
        pd.setProperty("code", code.name());
        pd.setProperty("correlationId", MDC.get(CorrelationIdFilter.MDC_KEY));
        return pd;
    }

    private static ProblemDetail validacao(String detail, List<Map<String, String>> erros,
                                           HttpServletRequest request) {
        ProblemDetail pd = problema(ErrorCode.VALIDACAO, detail, request);
        pd.setProperty("errors", erros);
        return pd;
    }

    private static Map<String, String> erroDeCampo(String campo, String mensagem) {
        Map<String, String> erro = new LinkedHashMap<>();
        erro.put("field", campo);
        erro.put("message", mensagem);
        return erro;
    }

    private static String nomeDoParametro(String nome, org.springframework.core.MethodParameter parametro) {
        return nome != null ? nome : "arg" + parametro.getParameterIndex();
    }

    private static ResponseEntity<ProblemDetail> resposta(ProblemDetail pd) {
        return ResponseEntity.status(pd.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }

    private static ResponseEntity<Object> comoObjeto(ProblemDetail pd) {
        return ResponseEntity.status(pd.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(pd);
    }

    private static HttpServletRequest servlet(WebRequest request) {
        return ((ServletWebRequest) request).getRequest();
    }
}

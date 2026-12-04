package br.com.portabilidade.adapter.out.central;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Assina toda requisição para a Central e verifica toda resposta antes que alguém leia o corpo (RNF-01, D27).
 * Quem assina é quem verifica: a resposta é conferida contra o {@code X-Signature} que este interceptor acabou de
 * gerar, então ela fica amarrada à requisição de origem por construção. Também propaga {@code X-Correlation-Id}
 * (D29).
 */
public final class HmacClientInterceptor implements ClientHttpRequestInterceptor {

    public static final String KEY_ID = "X-Key-Id";
    public static final String TIMESTAMP = "X-Timestamp";
    public static final String SIGNATURE = "X-Signature";
    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String CORRELATION_ID = "X-Correlation-Id";
    public static final String MDC_CORRELATION_ID = "correlationId";

    private static final Logger log = LoggerFactory.getLogger(HmacClientInterceptor.class);

    private final HmacSigner signer;
    private final String keyId;
    private final Clock clock;

    public HmacClientInterceptor(HmacSigner signer, String keyId, Clock clock) {
        this.signer = Objects.requireNonNull(signer, "signer");
        this.keyId = Objects.requireNonNull(keyId, "keyId");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        HttpHeaders headers = request.getHeaders();
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        String assinatura = signer.assinarRequisicao(request.getMethod().name(), pathComQuery(request.getURI()),
                timestamp, headers.getFirst(IDEMPOTENCY_KEY), body);
        headers.set(KEY_ID, keyId);
        headers.set(TIMESTAMP, timestamp);
        headers.set(SIGNATURE, assinatura);
        if (!headers.containsKey(CORRELATION_ID)) {
            headers.set(CORRELATION_ID, correlationId());
        }

        byte[] corpo;
        HttpStatusCode status;
        HttpHeaders respostaHeaders;
        try (ClientHttpResponse resposta = execution.execute(request, body)) {
            status = resposta.getStatusCode();
            respostaHeaders = HttpHeaders.readOnlyHttpHeaders(resposta.getHeaders());
            try (InputStream in = resposta.getBody()) {
                corpo = in.readAllBytes();
            }
        }
        verificar(request, status, respostaHeaders, corpo, assinatura);
        return new RespostaVerificada(status, respostaHeaders, corpo);
    }

    private void verificar(HttpRequest request, HttpStatusCode status, HttpHeaders headers, byte[] corpo,
                           String assinaturaRequisicao) {
        String timestamp = headers.getFirst(TIMESTAMP);
        String assinatura = headers.getFirst(SIGNATURE);
        String motivo = null;
        if (timestamp == null || assinatura == null) {
            motivo = "headers X-Timestamp/X-Signature ausentes";
        } else if (!signer.timestampDentroDaJanela(timestamp)) {
            motivo = "timestamp fora da janela (" + timestamp + ")";
        } else if (!signer.verificarResposta(status.value(), timestamp, assinaturaRequisicao, corpo, assinatura)) {
            motivo = "HMAC não confere com a requisição de origem";
        }
        if (motivo != null) {
            log.warn("Resposta da Central recusada: {} {} → {} ({})", request.getMethod(), request.getURI().getPath(),
                    status.value(), motivo);
            throw CentralErrorMapper.assinaturaInvalida(motivo);
        }
    }

    /** Path e query exatamente como vão na linha de requisição (percent-encoding preservado). */
    static String pathComQuery(URI uri) {
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        return uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery();
    }

    private static String correlationId() {
        String doMdc = MDC.get(MDC_CORRELATION_ID);
        return doMdc != null && !doMdc.isBlank() ? doMdc : UUID.randomUUID().toString();
    }

    /** Resposta já lida e verificada; o corpo fica em memória (respostas da Central são pequenas). */
    private record RespostaVerificada(HttpStatusCode status, HttpHeaders headers, byte[] corpo)
            implements ClientHttpResponse {

        @Override
        public HttpStatusCode getStatusCode() {
            return status;
        }

        @Override
        public String getStatusText() {
            return "";
        }

        @Override
        public HttpHeaders getHeaders() {
            return headers;
        }

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(corpo);
        }

        @Override
        public void close() {
            // nada a liberar: a conexão original já foi fechada depois da leitura
        }
    }
}

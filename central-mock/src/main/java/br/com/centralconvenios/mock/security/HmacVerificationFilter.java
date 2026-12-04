package br.com.centralconvenios.mock.security;

import br.com.centralconvenios.mock.api.ErroResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Verifica a assinatura HMAC de toda requisição, exceto {@code /admin/**} e {@code /actuator/**} (04 §Assinatura).
 * Falha → 401 {@code ASSINATURA_INVALIDA}, assinado pelo {@link HmacResponseSigningFilter}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class HmacVerificationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(HmacVerificationFilter.class);

    private final HmacSigner signer;
    private final HmacProperties props;
    private final ObjectMapper objectMapper;

    public HmacVerificationFilter(HmacSigner signer, HmacProperties props, ObjectMapper objectMapper) {
        this.signer = signer;
        this.props = props;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/admin/") || path.equals("/admin")
                || path.startsWith("/actuator/") || path.equals("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        CachedBodyHttpServletRequest requisicao = new CachedBodyHttpServletRequest(request);
        String pathComQuery = request.getQueryString() == null
                ? request.getRequestURI()
                : request.getRequestURI() + "?" + request.getQueryString();

        boolean keyIdConhecido = props.keyId().equals(request.getHeader(HmacHeaders.KEY_ID));
        boolean assinaturaValida = keyIdConhecido && signer.verificarRequisicao(
                request.getMethod(),
                pathComQuery,
                request.getHeader(HmacHeaders.TIMESTAMP),
                request.getHeader(HmacHeaders.IDEMPOTENCY_KEY),
                requisicao.corpo(),
                request.getHeader(HmacHeaders.SIGNATURE));

        if (!assinaturaValida) {
            log.warn("Assinatura inválida: {} {} (keyIdConhecido={})", request.getMethod(), pathComQuery,
                    keyIdConhecido);
            responder401(response);
            return;
        }
        chain.doFilter(requisicao, response);
    }

    private void responder401(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(),
                new ErroResponse("ASSINATURA_INVALIDA", "Assinatura HMAC ausente, inválida ou fora da janela de tempo."));
    }
}

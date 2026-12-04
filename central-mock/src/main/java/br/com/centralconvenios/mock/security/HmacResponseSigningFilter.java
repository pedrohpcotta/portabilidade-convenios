package br.com.centralconvenios.mock.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Arrays;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * Filtro mais externo: assina TODA resposta, inclusive erros e o 401 do {@link HmacVerificationFilter} (04, D5).
 * {@code responseStringToSign = status \n X-Timestamp \n X-Signature-da-requisição (ou "") \n sha256(corpo)}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class HmacResponseSigningFilter extends OncePerRequestFilter {

    private final HmacSigner signer;
    private final Clock clock;

    public HmacResponseSigningFilter(HmacSigner signer, Clock clock) {
        this.signer = signer;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        ContentCachingResponseWrapper resposta = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(request, resposta);
        } finally {
            if (Boolean.TRUE.equals(request.getAttribute(HmacHeaders.ATRIBUTO_TRUNCAR_CORPO))) {
                truncar(resposta);
            }
            String timestamp = String.valueOf(clock.instant().getEpochSecond());
            String assinatura = signer.assinarResposta(resposta.getStatus(), timestamp,
                    request.getHeader(HmacHeaders.SIGNATURE), resposta.getContentAsByteArray());
            if (Boolean.TRUE.equals(request.getAttribute(HmacHeaders.ATRIBUTO_CORROMPER_ASSINATURA))) {
                assinatura = corromper(assinatura);
            }
            resposta.setHeader(HmacHeaders.TIMESTAMP, timestamp);
            resposta.setHeader(HmacHeaders.SIGNATURE, assinatura);
            resposta.copyBodyToResponse();
        }
    }

    /** Mantém só a primeira metade do corpo: o JSON fica inválido, o status e a assinatura continuam corretos. */
    private static void truncar(ContentCachingResponseWrapper resposta) throws IOException {
        byte[] corpo = resposta.getContentAsByteArray();
        if (corpo.length < 2) {
            return;
        }
        resposta.resetBuffer();
        resposta.getOutputStream().write(Arrays.copyOf(corpo, corpo.length / 2));
    }

    /** Troca o primeiro caractere por outro do alfabeto Base64: continua Base64 válido, mas não bate. */
    private static String corromper(String assinatura) {
        char trocado = assinatura.charAt(0) == 'A' ? 'B' : 'A';
        return trocado + assinatura.substring(1);
    }
}

package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** T4.1 — X-Correlation-Id gerado ou propagado, no MDC durante a requisição e no header da resposta (RNF-08, D39). */
class CorrelationIdFilterTest {

    private final CorrelationIdFilter filtro = new CorrelationIdFilter();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/convenios");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final AtomicReference<String> noMdcDuranteACadeia = new AtomicReference<>();
    private final FilterChain cadeia = (req, res) -> noMdcDuranteACadeia.set(MDC.get("correlationId"));

    @AfterEach
    void limpar() {
        MDC.clear();
    }

    @Test
    void deveGerarCorrelationIdQuandoAusente() throws Exception {
        filtro.doFilter(request, response, cadeia);

        String gerado = response.getHeader("X-Correlation-Id");
        assertThat(gerado).isNotBlank();
        assertThat(UUID.fromString(gerado)).isNotNull();
        assertThat(noMdcDuranteACadeia.get()).isEqualTo(gerado);
    }

    @Test
    void devePropagarCorrelationIdValidoRecebido() throws Exception {
        request.addHeader("X-Correlation-Id", "c0ffee-1234-abcd");

        filtro.doFilter(request, response, cadeia);

        assertThat(response.getHeader("X-Correlation-Id")).isEqualTo("c0ffee-1234-abcd");
        assertThat(noMdcDuranteACadeia.get()).isEqualTo("c0ffee-1234-abcd");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "com espaço", "quebra\nde-linha", "<script>", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"})
    void deveTrocarCorrelationIdInvalidoPorUmGerado(String invalido) throws Exception {
        request.addHeader("X-Correlation-Id", invalido);

        filtro.doFilter(request, response, cadeia);

        String usado = response.getHeader("X-Correlation-Id");
        assertThat(usado).isNotEqualTo(invalido);
        assertThat(UUID.fromString(usado)).isNotNull();
        assertThat(noMdcDuranteACadeia.get()).isEqualTo(usado);
    }

    @Test
    void deveLimparOMdcAoFinal() throws Exception {
        filtro.doFilter(request, response, cadeia);

        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void deveColocarOHeaderELimparOMdcMesmoQuandoACadeiaFalha() {
        FilterChain falha = (req, res) -> {
            throw new IllegalStateException("boom");
        };

        assertThatThrownBy(() -> filtro.doFilter(request, response, falha)).isInstanceOf(IllegalStateException.class);

        assertThat(response.getHeader("X-Correlation-Id")).isNotBlank();
        assertThat(MDC.get("correlationId")).isNull();
    }
}

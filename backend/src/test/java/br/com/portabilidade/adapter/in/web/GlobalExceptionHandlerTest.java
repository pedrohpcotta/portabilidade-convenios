package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import br.com.portabilidade.domain.operacao.StatusOperacao;
import br.com.portabilidade.domain.operacao.TransicaoInvalidaException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * T4.1 — tradução de toda família de exceção para ProblemDetail (05 §Erros): status, {@code code}, {@code type},
 * {@code instance} e {@code correlationId} igual ao header. Controller de fixture lança cada exceção.
 */
class GlobalExceptionHandlerTest {

    private static final String SEGREDO = "senha-do-banco-no-stacktrace";

    /** Exceção que o fixture vai lançar no próximo GET /fixture/lancar. */
    static Supplier<RuntimeException> proxima;

    record ContaFixture(@NotBlank @Pattern(regexp = "\\d{1,12}-\\d", message = "formato inválido") String conta) {
    }

    record CorpoFixture(@NotBlank String beneficiarioId, @Valid ContaFixture contaRecebimento) {
    }

    @RestController
    static class FixtureController {

        @GetMapping("/fixture/lancar")
        String lancar() {
            throw proxima.get();
        }

        @PostMapping("/fixture/corpo")
        String corpo(@Valid @RequestBody CorpoFixture corpo) {
            return "ok";
        }

        @GetMapping("/fixture/numero")
        String numero(@RequestParam int page) {
            return "ok";
        }

        @GetMapping("/fixture/obrigatorio")
        String obrigatorio(@RequestParam String beneficiarioId) {
            return "ok";
        }

        @GetMapping("/fixture/operacoes/{id}")
        String porId(@PathVariable UUID id) {
            return "ok";
        }
    }

    private MockMvc mvc;

    @BeforeEach
    void montar() {
        mvc = MockMvcBuilders.standaloneSetup(new FixtureController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new CorrelationIdFilter())
                .build();
    }

    static Stream<Arguments> excecoes() {
        return Stream.of(
                Arguments.of((Supplier<RuntimeException>) AceiteTermoObrigatorioException::new,
                        400, "ACEITE_TERMO_OBRIGATORIO"),
                Arguments.of((Supplier<RuntimeException>) () -> new IdempotencyKeyObrigatoriaException("ausente"),
                        400, "IDEMPOTENCY_KEY_OBRIGATORIA"),
                Arguments.of((Supplier<RuntimeException>) AutorizacaoAusenteException::new,
                        403, "AUTORIZACAO_AUSENTE"),
                Arguments.of((Supplier<RuntimeException>) () -> new OperacaoNaoEncontradaException(UUID.randomUUID()),
                        404, "OPERACAO_NAO_ENCONTRADA"),
                Arguments.of((Supplier<RuntimeException>) () -> new ParcelaEmOutraOperacaoException(List.of("PAR-1")),
                        409, "PARCELA_EM_OUTRA_OPERACAO"),
                Arguments.of((Supplier<RuntimeException>) () ->
                        new TransicaoInvalidaException(StatusOperacao.PENDENTE, "reenviar"),
                        409, "ACAO_NAO_PERMITIDA"),
                Arguments.of((Supplier<RuntimeException>) () -> new IdempotencyKeyReutilizadaException("k"),
                        422, "IDEMPOTENCY_KEY_REUTILIZADA"),
                Arguments.of((Supplier<RuntimeException>) () ->
                        new ParcelaInelegivelException("PAR-1", "STATUS_NAO_ABERTA"),
                        422, "PARCELA_INELEGIVEL"),
                Arguments.of((Supplier<RuntimeException>) () ->
                        new ParcelasInvalidasException(ParcelasInvalidasException.Problema.VAZIAS),
                        422, "PARCELAS_VAZIAS"),
                Arguments.of((Supplier<RuntimeException>) () ->
                        new ParcelasInvalidasException(ParcelasInvalidasException.Problema.DUPLICADA),
                        422, "PARCELA_DUPLICADA"),
                Arguments.of((Supplier<RuntimeException>) () -> new CentralIndisponivelException("fora", 503, null, null),
                        503, "CENTRAL_INDISPONIVEL"),
                Arguments.of((Supplier<RuntimeException>) () -> new CentralTimeoutException("lenta", null, null),
                        504, "CENTRAL_TIMEOUT"),
                Arguments.of((Supplier<RuntimeException>) () -> new CentralRespostaInvalidaException("hmac", 200, null),
                        502, "CENTRAL_RESPOSTA_INVALIDA"),
                Arguments.of((Supplier<RuntimeException>) () ->
                        new CentralErroClienteException(401, "ASSINATURA_INVALIDA"),
                        502, "CENTRAL_RESPOSTA_INVALIDA"),
                Arguments.of((Supplier<RuntimeException>) () ->
                        new CentralRejeicaoException(403, "AUTORIZACAO_NAO_ENCONTRADA", "sem opt-in"),
                        403, "AUTORIZACAO_AUSENTE"),
                Arguments.of((Supplier<RuntimeException>) () ->
                        new CentralRejeicaoException(422, "PARCELA_INDISPONIVEL", "indisponível"),
                        502, "CENTRAL_RESPOSTA_INVALIDA"),
                Arguments.of((Supplier<RuntimeException>) () -> new IllegalStateException(SEGREDO),
                        500, "ERRO_INTERNO"));
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("excecoes")
    void deveTraduzirCadaExcecaoParaProblemDetailComCodeECorrelationId(Supplier<RuntimeException> excecao,
                                                                      int status, String code) throws Exception {
        proxima = excecao;

        MvcResult r = mvc.perform(get("/fixture/lancar").header("X-Correlation-Id", "corr-123"))
                .andExpect(status().is(status))
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PROBLEM_JSON_VALUE))
                .andExpect(header().string("X-Correlation-Id", "corr-123"))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.correlationId").value("corr-123"))
                .andExpect(jsonPath("$.instance").value("/fixture/lancar"))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.type").value(ErrorCode.valueOf(code).type().toString()))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andReturn();

        assertThat(r.getResponse().getContentAsString()).doesNotContain(SEGREDO);
    }

    @Test
    void todaSubclasseDeNegocioETodaFalhaDaCentralTemTraducao() {
        // A tradução é um switch exaustivo sobre as hierarquias sealed: o compilador impede subclasse sem código.
        assertThat(NegocioException.class.isSealed()).isTrue();
        assertThat(CentralIntegracaoException.class.isSealed()).isTrue();
        List<Class<?>> cobertas = new java.util.ArrayList<>(excecoes()
                .map(a -> (Class<?>) ((Supplier<?>) a.get()[0]).get().getClass()).toList());
        cobertas.add(DadosInvalidosException.class); // coberta em dadosInvalidosDaAplicacaoViraValidacaoNoCampo
        assertThat(cobertas).as("toda NegocioException tem teste de tradução")
                .contains(NegocioException.class.getPermittedSubclasses());
    }

    @Test
    void erroDeCorpoInvalidoViraValidacaoComErrosSemOValorRejeitado() throws Exception {
        MvcResult r = mvc.perform(post("/fixture/corpo").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"beneficiarioId\":\"\",\"contaRecebimento\":{\"conta\":\"9999999-XX\"}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACAO"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[?(@.field == 'beneficiarioId')].message").isNotEmpty())
                .andExpect(jsonPath("$.errors[?(@.field == 'contaRecebimento.conta')].message")
                        .value("formato inválido"))
                .andReturn();

        assertThat(r.getResponse().getContentAsString()).doesNotContain("9999999-XX");
    }

    @Test
    void contaRecebimentoInvalidaDoDominioViraValidacaoNoCampo() throws Exception {
        proxima = () -> new ContaRecebimentoInvalidaException("agencia", "deve ter 4 dígitos");

        mvc.perform(get("/fixture/lancar"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACAO"))
                .andExpect(jsonPath("$.errors[0].field").value("contaRecebimento.agencia"))
                .andExpect(jsonPath("$.errors[0].message").value("deve ter 4 dígitos"));
    }

    @Test
    void dadosInvalidosDaAplicacaoViraValidacaoNoCampo() throws Exception {
        proxima = () -> new DadosInvalidosException("convenioId", "convênio inexistente");

        mvc.perform(get("/fixture/lancar"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACAO"))
                .andExpect(jsonPath("$.errors[0].field").value("convenioId"))
                .andExpect(jsonPath("$.errors[0].message").value("convênio inexistente"));
    }

    @Test
    void jsonIlegivelViraValidacao() throws Exception {
        mvc.perform(post("/fixture/corpo").contentType(MediaType.APPLICATION_JSON).content("{nao é json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACAO"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void parametroComTipoErradoViraValidacao() throws Exception {
        mvc.perform(get("/fixture/numero").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACAO"))
                .andExpect(jsonPath("$.errors[0].field").value("page"));
        mvc.perform(get("/fixture/operacoes/nao-e-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACAO"));
    }

    @Test
    void parametroObrigatorioAusenteViraValidacao() throws Exception {
        mvc.perform(get("/fixture/obrigatorio"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACAO"))
                .andExpect(jsonPath("$.errors[0].field").value("beneficiarioId"));
    }

    @Test
    void detalhesExtrasDasRegrasDeParcelaVaoNoCorpo() throws Exception {
        proxima = () -> new ParcelaEmOutraOperacaoException(List.of("PAR-1", "PAR-2"));
        mvc.perform(get("/fixture/lancar"))
                .andExpect(jsonPath("$.parcelas").value(org.hamcrest.Matchers.contains("PAR-1", "PAR-2")));

        proxima = () -> new ParcelaInelegivelException("PAR-9", "DATA_PASSADA");
        mvc.perform(get("/fixture/lancar"))
                .andExpect(jsonPath("$.parcelaId").value("PAR-9"))
                .andExpect(jsonPath("$.motivo").value("DATA_PASSADA"));
    }
}

package br.com.portabilidade.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.portabilidade.application.port.out.CarteiraRepositoryPort;
import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import br.com.portabilidade.domain.operacao.ErroIntegracao;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.FaseRejeicao;
import br.com.portabilidade.domain.operacao.LimitesConsulta;
import br.com.portabilidade.domain.operacao.LimitesEnvio;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.OperacaoCriada;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** T4.5 — GET /operacoes (RF-08), detalhe, trilha (RF-05) e carteira (RF-07, CA-07.3). */
class OperacaoConsultaApiTest extends ApiTestBase {

    private static final Instant T0 = Instant.parse("2026-12-01T12:00:00Z");
    private static final ContaRecebimento CONTA = new ContaRecebimento("341", "1234", "56789-0");
    private static final LimitesConsulta LIMITES = new LimitesConsulta(30, Duration.ofMinutes(10));

    @Autowired
    private OperacaoRepositoryPort operacoes;

    @Autowired
    private EventoRepositoryPort eventos;

    @Autowired
    private CarteiraRepositoryPort carteira;

    private final AtomicInteger sequencia = new AtomicInteger();

    /** Operação criada {@code minutos} depois de T0, levada até {@code status} pelas transições do domínio. */
    private Operacao operacao(String beneficiarioId, StatusOperacao status, int minutos) {
        Instant criadaEm = T0.plus(Duration.ofMinutes(minutos));
        Instant depois = criadaEm.plusSeconds(30);
        int n = sequencia.incrementAndGet();
        OperacaoCriada criada = Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "a".repeat(64),
                beneficiarioId, List.of(
                        new ParcelaOperacao("PAR-" + n + "-A", "CONV-001", new BigDecimal("350.25"),
                                LocalDate.parse("2027-01-05")),
                        new ParcelaOperacao("PAR-" + n + "-B", "CONV-001", new BigDecimal("100.00"),
                                LocalDate.parse("2027-02-05"))),
                "NOVA-CREDORA-SA", CONTA, criadaEm);
        Operacao op = criada.operacao();
        List<EventoOperacao> trilha = new ArrayList<>(criada.eventos());
        switch (status) {
            case SOLICITADA -> { }
            case PENDENTE -> trilha.addAll(op.aceitarProtocolo("PROT-" + n, false, depois, depois, LIMITES));
            case REJEITADA -> trilha.addAll(op.rejeitar("PARCELA_INDISPONIVEL", FaseRejeicao.ENVIO, 422, depois));
            case FALHA_ENVIO -> trilha.addAll(op.registrarFalhaEnvio(
                    new ErroIntegracao("ERRO_CLIENTE", 400, "bug"), false, null, depois, new LimitesEnvio(6)));
            case EXPIRADA -> {
                trilha.addAll(op.aceitarProtocolo("PROT-" + n, false, depois, depois, LIMITES));
                trilha.addAll(op.registrarConsultaPendente(depois, depois.plus(Duration.ofMinutes(11)), LIMITES));
            }
            case CONFIRMADA, CONCLUIDA -> {
                trilha.addAll(op.aceitarProtocolo("PROT-" + n, false, depois, depois, LIMITES));
                trilha.addAll(op.confirmar(depois.plusSeconds(1)));
                if (status == StatusOperacao.CONCLUIDA) {
                    trilha.addAll(op.concluir(depois.plusSeconds(1)));
                }
            }
        }
        Operacao salva = operacoes.salvar(op);
        eventos.anexar(salva.id(), trilha);
        assertThat(salva.status()).isEqualTo(status);
        return salva;
    }

    // ---------- listagem (RF-08) ----------

    @Test
    void devePaginarOrdenandoPorCriadaEmDesc() {
        for (int i = 0; i < 25; i++) {
            operacao(BENEFICIARIO, StatusOperacao.SOLICITADA, i);
        }

        Resposta pagina0 = get("/api/v1/operacoes?beneficiarioId=" + BENEFICIARIO);
        Resposta pagina1 = get("/api/v1/operacoes?beneficiarioId=" + BENEFICIARIO + "&page=1");

        assertThat(pagina0.status()).isEqualTo(200);
        assertThat(pagina0.corpo().get("content")).hasSize(20);
        assertThat(pagina0.corpo().get("page").asInt()).isZero();
        assertThat(pagina0.corpo().get("size").asInt()).isEqualTo(20);
        assertThat(pagina0.corpo().get("totalElements").asLong()).isEqualTo(25);
        assertThat(pagina0.corpo().get("totalPages").asInt()).isEqualTo(2);
        assertThat(pagina1.corpo().get("content")).hasSize(5);
        List<Instant> criadas = new ArrayList<>();
        pagina0.corpo().get("content").forEach(o -> criadas.add(Instant.parse(o.get("criadaEm").asText())));
        pagina1.corpo().get("content").forEach(o -> criadas.add(Instant.parse(o.get("criadaEm").asText())));
        assertThat(criadas).hasSize(25).isSortedAccordingTo(java.util.Comparator.reverseOrder());
        assertThat(criadas.get(0)).isEqualTo(T0.plus(Duration.ofMinutes(24)));
    }

    @Test
    void deveFiltrarPorBeneficiarioEPorMultiplosStatus() {
        Operacao solicitada = operacao(BENEFICIARIO, StatusOperacao.SOLICITADA, 1);
        Operacao pendente = operacao(BENEFICIARIO, StatusOperacao.PENDENTE, 2);
        operacao(BENEFICIARIO, StatusOperacao.REJEITADA, 3);
        operacao(BENEFICIARIO, StatusOperacao.CONCLUIDA, 4);
        operacao("99999999999", StatusOperacao.PENDENTE, 5);

        Resposta r = get("/api/v1/operacoes?beneficiarioId=" + BENEFICIARIO + "&status=PENDENTE&status=SOLICITADA");
        Resposta todosOsBeneficiarios = get("/api/v1/operacoes?status=PENDENTE");
        Resposta semFiltro = get("/api/v1/operacoes");

        assertThat(r.corpo().get("content").findValuesAsText("id"))
                .containsExactly(pendente.id().toString(), solicitada.id().toString());
        assertThat(todosOsBeneficiarios.corpo().get("totalElements").asLong()).isEqualTo(2);
        assertThat(semFiltro.corpo().get("totalElements").asLong()).isEqualTo(5);
    }

    @Test
    void resumoTemAsColunasDoPainel() {
        Operacao op = operacao(BENEFICIARIO, StatusOperacao.PENDENTE, 1);

        JsonNode resumo = get("/api/v1/operacoes?beneficiarioId=" + BENEFICIARIO).corpo().get("content").get(0);

        assertThat(resumo.get("id").asText()).isEqualTo(op.id().toString());
        assertThat(resumo.get("beneficiarioId").asText()).isEqualTo(BENEFICIARIO);
        assertThat(resumo.get("quantidadeParcelas").asInt()).isEqualTo(2);
        assertThat(resumo.get("valorTotal").decimalValue()).isEqualByComparingTo("450.25");
        assertThat(resumo.get("status").asText()).isEqualTo("PENDENTE");
        assertThat(resumo.get("statusExibicao").asText()).isEqualTo("PENDENTE");
        assertThat(resumo.get("protocolo").asText()).startsWith("PROT-");
        assertThat(resumo.get("criadaEm").asText()).isEqualTo(T0.plus(Duration.ofMinutes(1)).toString());
        assertThat(resumo.get("atualizadaEm").asText()).isNotBlank();
    }

    @Test
    void parametrosDePaginacaoOuStatusInvalidosDevolvemValidacao() {
        for (String query : List.of("size=101", "size=0", "page=-1", "status=INEXISTENTE", "page=abc")) {
            Resposta r = get("/api/v1/operacoes?" + query);

            assertThat(r.status()).as(query).isEqualTo(400);
            assertThat(r.corpo().get("code").asText()).as(query).isEqualTo("VALIDACAO");
            assertThat(r.corpo().get("errors").get(0).get("field").asText()).as(query)
                    .isEqualTo(query.substring(0, query.indexOf('=')));
        }
        assertThat(get("/api/v1/operacoes?size=100").status()).isEqualTo(200);
    }

    // ---------- detalhe e trilha (RF-04, RF-05) ----------

    @Test
    void detalheTrazStatusExibicaoTerminalAcoesEContaMascarada() {
        Operacao falha = operacao(BENEFICIARIO, StatusOperacao.FALHA_ENVIO, 1);
        Operacao expirada = operacao(BENEFICIARIO, StatusOperacao.EXPIRADA, 2);
        Operacao pendente = operacao(BENEFICIARIO, StatusOperacao.PENDENTE, 3);

        JsonNode f = get("/api/v1/operacoes/" + falha.id()).corpo();
        JsonNode e = get("/api/v1/operacoes/" + expirada.id()).corpo();
        Resposta p = get("/api/v1/operacoes/" + pendente.id());

        assertThat(f.get("statusExibicao").asText()).isEqualTo("FALHA");
        assertThat(f.get("terminal").asBoolean()).isTrue();
        assertThat(f.get("acoesDisponiveis").get(0).asText()).isEqualTo("REENVIAR");
        assertThat(e.get("acoesDisponiveis").get(0).asText()).isEqualTo("RECONSULTAR");
        assertThat(e.get("statusExibicao").asText()).isEqualTo("FALHA");
        assertThat(p.status()).isEqualTo(200);
        assertThat(p.corpo().get("terminal").asBoolean()).isFalse();
        assertThat(p.corpo().get("acoesDisponiveis")).isEmpty();
        assertThat(p.corpo().get("protocolo").asText()).startsWith("PROT-");
        assertThat(p.corpo().get("proximaTentativaEm").asText()).isNotBlank();
        assertThat(p.corpo().get("contaRecebimento").get("contaMascarada").asText()).isEqualTo("*****-0");
        assertThat(p.corpo().get("eventos").findValuesAsText("tipo"))
                .containsExactly("OPERACAO_SOLICITADA", "ENVIO_ACEITO");
        assertThat(p.bruto()).doesNotContain("56789-0");
    }

    @Test
    void eventosDaOperacaoEmOrdemCronologica() {
        Operacao op = operacao(BENEFICIARIO, StatusOperacao.CONCLUIDA, 1);

        Resposta r = get("/api/v1/operacoes/" + op.id() + "/eventos");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.corpo().findValuesAsText("tipo")).containsExactly("OPERACAO_SOLICITADA", "ENVIO_ACEITO",
                "OPERACAO_CONFIRMADA", "CONTA_RECEBIMENTO_ATUALIZADA");
        List<Long> ids = new ArrayList<>();
        r.corpo().forEach(ev -> ids.add(ev.get("id").asLong()));
        assertThat(ids).isSorted();
        JsonNode aceito = r.corpo().get(1);
        assertThat(aceito.get("statusAnterior").asText()).isEqualTo("SOLICITADA");
        assertThat(aceito.get("statusNovo").asText()).isEqualTo("PENDENTE");
        assertThat(aceito.get("origem").asText()).isEqualTo("CENTRAL");
        assertThat(aceito.get("detalhe").get("protocolo").asText()).startsWith("PROT-");
        assertThat(aceito.get("ocorridoEm").asText()).endsWith("Z");
    }

    @Test
    void operacaoInexistenteDevolve404NoDetalheENosEventos() {
        for (String path : List.of("/api/v1/operacoes/" + UUID.randomUUID(),
                "/api/v1/operacoes/" + UUID.randomUUID() + "/eventos")) {
            Resposta r = get(path);

            assertThat(r.status()).as(path).isEqualTo(404);
            assertThat(r.corpo().get("code").asText()).isEqualTo("OPERACAO_NAO_ENCONTRADA");
        }
    }

    // ---------- carteira (RF-07) ----------

    @Test
    void carteiraListaAsParcelasPortadasComContaMascarada() {
        Operacao op = operacao(BENEFICIARIO, StatusOperacao.CONCLUIDA, 1);
        Instant incluidaEm = T0.plus(Duration.ofHours(1));
        carteira.incluir(List.of(new CarteiraRecebivel(UUID.randomUUID(), op.parcelaIds().get(0), op.id(),
                BENEFICIARIO, "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-01-05"), CONTA, incluidaEm)));

        Resposta r = get("/api/v1/carteira?beneficiarioId=" + BENEFICIARIO);
        Resposta vazia = get("/api/v1/carteira?beneficiarioId=00000000000");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.corpo()).hasSize(1);
        JsonNode item = r.corpo().get(0);
        assertThat(item.get("parcelaId").asText()).isEqualTo(op.parcelaIds().get(0));
        assertThat(item.get("operacaoId").asText()).isEqualTo(op.id().toString());
        assertThat(item.get("convenioId").asText()).isEqualTo("CONV-001");
        assertThat(item.get("valor").decimalValue()).isEqualByComparingTo("350.25");
        assertThat(item.get("dataDesconto").asText()).isEqualTo("2027-01-05");
        assertThat(item.get("contaRecebimento").get("contaMascarada").asText()).isEqualTo("*****-0");
        assertThat(item.get("contaRecebimento").get("banco").asText()).isEqualTo("341");
        assertThat(item.get("incluidaEm").asText()).isEqualTo(incluidaEm.toString());
        assertThat(r.bruto()).doesNotContain("56789-0");
        assertThat(vazia.corpo()).isEmpty();
    }

    @Test
    void carteiraSemBeneficiarioDevolveValidacao() {
        Resposta r = get("/api/v1/carteira");

        assertThat(r.status()).isEqualTo(400);
        assertThat(r.corpo().get("errors").get(0).get("field").asText()).isEqualTo("beneficiarioId");
    }
}

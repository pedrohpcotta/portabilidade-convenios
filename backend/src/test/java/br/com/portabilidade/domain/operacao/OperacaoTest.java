package br.com.portabilidade.domain.operacao;

import static br.com.portabilidade.domain.operacao.StatusOperacao.CONCLUIDA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.CONFIRMADA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.EXPIRADA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.FALHA_ENVIO;
import static br.com.portabilidade.domain.operacao.StatusOperacao.PENDENTE;
import static br.com.portabilidade.domain.operacao.StatusOperacao.REJEITADA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.SOLICITADA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.domain.shared.DomainException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** U-02 e U-03 — eventos de cada comportamento e estado intacto em ação inválida (03, D15–D19). */
class OperacaoTest {

    static final Instant T0 = Instant.parse("2026-12-03T22:00:00Z");
    static final Instant T1 = T0.plusSeconds(10);
    static final LimitesEnvio LIMITES_ENVIO = new LimitesEnvio(6);
    static final LimitesConsulta LIMITES_CONSULTA = new LimitesConsulta(3, Duration.ofMinutes(10));
    static final ErroIntegracao ERRO_503 = new ErroIntegracao("CENTRAL_INDISPONIVEL", 503, "indisponível");
    static final ContaRecebimento CONTA = new ContaRecebimento("341", "1234", "56789-0");
    static final List<ParcelaOperacao> PARCELAS = List.of(
            new ParcelaOperacao("PAR-1", "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-01-05")),
            new ParcelaOperacao("PAR-2", "CONV-002", new BigDecimal("350.25"), LocalDate.parse("2027-02-05")));

    static OperacaoCriada solicitarNova() {
        return Operacao.solicitar(UUID.randomUUID(), UUID.randomUUID().toString(), "a".repeat(64), "12345678900",
                PARCELAS, "NOVA-CREDORA-SA", CONTA, T0);
    }

    /** Operação já no status pedido, montada direto pelo estado (sem passar pelas transições). */
    static Operacao emStatus(StatusOperacao status) {
        DadosOperacao base = solicitarNova().operacao().dados();
        boolean comProtocolo = status != SOLICITADA && status != FALHA_ENVIO;
        return Operacao.reconstituir(new DadosOperacao(base.id(), base.idempotencyKey(), base.requestHash(),
                base.beneficiarioId(), base.parcelas(), base.credorCessionario(), base.contaRecebimento(),
                comProtocolo ? "PROT-1" : null, status, status == REJEITADA ? "MOTIVO" : null,
                1, status == PENDENTE ? 1 : 0, status == SOLICITADA || status == PENDENTE ? T0 : null,
                comProtocolo ? T0.plus(Duration.ofMinutes(10)) : null, T0, T0, 3));
    }

    static EventoOperacao unico(List<EventoOperacao> eventos) {
        assertThat(eventos).hasSize(1);
        return eventos.getFirst();
    }

    static void assertEvento(EventoOperacao e, TipoEvento tipo, StatusOperacao anterior, StatusOperacao novo,
                             OrigemEvento origem) {
        assertThat(e.tipo()).isEqualTo(tipo);
        assertThat(e.statusAnterior()).isEqualTo(anterior);
        assertThat(e.statusNovo()).isEqualTo(novo);
        assertThat(e.origem()).isEqualTo(origem);
    }

    @Nested
    class Solicitar {

        @Test
        void deveCriarSolicitadaComEventoOperacaoSolicitada() {
            OperacaoCriada criada = solicitarNova();
            DadosOperacao d = criada.operacao().dados();

            assertThat(d.status()).isEqualTo(SOLICITADA);
            assertThat(d.proximaTentativaEm()).isEqualTo(T0);
            assertThat(d.criadaEm()).isEqualTo(T0);
            assertThat(d.atualizadaEm()).isEqualTo(T0);
            assertThat(d.tentativasEnvio()).isZero();
            assertThat(d.tentativasConsulta()).isZero();
            assertThat(d.protocolo()).isNull();
            EventoOperacao e = unico(criada.eventos());
            assertEvento(e, TipoEvento.OPERACAO_SOLICITADA, null, SOLICITADA, OrigemEvento.USUARIO);
            assertThat(e.ocorridoEm()).isEqualTo(T0);
            assertThat(e.detalhe()).containsEntry("parcelas", List.of("PAR-1", "PAR-2"))
                    .containsEntry("valorTotal", new BigDecimal("700.50"))
                    .containsEntry("contaMascarada", "*****-0");
        }

        @Test
        void deveRecusarSemParcelasOuComParcelaRepetida() {
            UUID id = UUID.randomUUID();
            assertThatThrownBy(() -> Operacao.solicitar(id, "k", "h", "b", List.of(), "C", CONTA, T0))
                    .isInstanceOf(DomainException.class);
            assertThatThrownBy(() -> Operacao.solicitar(id, "k", "h", "b",
                    List.of(PARCELAS.getFirst(), PARCELAS.getFirst()), "C", CONTA, T0))
                    .isInstanceOf(DomainException.class);
        }

        @Test
        void eventosDevolvidosSaoImutaveis() {
            List<EventoOperacao> eventos = solicitarNova().eventos();
            assertThatThrownBy(() -> eventos.add(eventos.getFirst())).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> eventos.getFirst().detalhe().put("x", 1))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Nested
    class Envio {

        @Test
        void falhaRetentavelMantemSolicitadaComEventoSemTransicao() {
            Operacao op = solicitarNova().operacao();
            Instant proxima = T1.plusSeconds(2);

            EventoOperacao e = unico(op.registrarFalhaEnvio(ERRO_503, true, proxima, T1, LIMITES_ENVIO));

            assertEvento(e, TipoEvento.ENVIO_TENTATIVA_FALHOU, SOLICITADA, SOLICITADA, OrigemEvento.SISTEMA);
            assertThat(e.detalhe()).containsEntry("tentativa", 1).containsEntry("proximaTentativaEm", proxima);
            assertThat(e.detalhe().get("erro")).isEqualTo(Map.of("tipo", "CENTRAL_INDISPONIVEL", "httpStatus", 503,
                    "mensagem", "indisponível"));
            assertThat(op.dados().tentativasEnvio()).isEqualTo(1);
            assertThat(op.dados().proximaTentativaEm()).isEqualTo(proxima);
            assertThat(op.dados().atualizadaEm()).isEqualTo(T1);
        }

        /** U-03: com max 6, as 5 primeiras falhas são retentáveis e a 6ª é definitiva. */
        @Test
        void sextaFalhaRetentavelLevaAFalhaEnvio() {
            Operacao op = solicitarNova().operacao();
            for (int i = 1; i <= 5; i++) {
                assertEvento(unico(op.registrarFalhaEnvio(ERRO_503, true, T1, T1, LIMITES_ENVIO)),
                        TipoEvento.ENVIO_TENTATIVA_FALHOU, SOLICITADA, SOLICITADA, OrigemEvento.SISTEMA);
            }

            EventoOperacao e = unico(op.registrarFalhaEnvio(ERRO_503, true, T1, T1, LIMITES_ENVIO));

            assertEvento(e, TipoEvento.ENVIO_FALHOU_DEFINITIVO, SOLICITADA, FALHA_ENVIO, OrigemEvento.SISTEMA);
            assertThat(e.detalhe()).containsEntry("motivo", "TENTATIVAS_ESGOTADAS");
            assertThat(op.dados().tentativasEnvio()).isEqualTo(6);
            assertThat(op.dados().proximaTentativaEm()).isNull();
        }

        /** U-03: erro não retentável vai direto para FALHA_ENVIO. */
        @Test
        void falhaNaoRetentavelLevaDiretoAFalhaEnvio() {
            Operacao op = solicitarNova().operacao();
            ErroIntegracao erro400 = new ErroIntegracao("CENTRAL_REQUISICAO_INVALIDA", 400, "dados inválidos");

            EventoOperacao e = unico(op.registrarFalhaEnvio(erro400, false, T1, T1, LIMITES_ENVIO));

            assertEvento(e, TipoEvento.ENVIO_FALHOU_DEFINITIVO, SOLICITADA, FALHA_ENVIO, OrigemEvento.SISTEMA);
            assertThat(e.detalhe()).containsEntry("motivo", "NAO_RETENTAVEL");
            assertThat(op.dados().tentativasEnvio()).isEqualTo(1);
        }

        @Test
        void aceitarProtocoloVaiParaPendenteComPrazoDeConsulta() {
            Operacao op = solicitarNova().operacao();
            Instant proximaConsulta = T1.plusSeconds(2);

            EventoOperacao e = unico(op.aceitarProtocolo("PROT-9", true, proximaConsulta, T1, LIMITES_CONSULTA));

            assertEvento(e, TipoEvento.ENVIO_ACEITO, SOLICITADA, PENDENTE, OrigemEvento.CENTRAL);
            assertThat(e.detalhe()).containsEntry("httpStatus", 202).containsEntry("protocolo", "PROT-9")
                    .containsEntry("replay", true);
            DadosOperacao d = op.dados();
            assertThat(d.protocolo()).isEqualTo("PROT-9");
            assertThat(d.prazoConsultaAte()).isEqualTo(T1.plus(Duration.ofMinutes(10)));
            assertThat(d.proximaTentativaEm()).isEqualTo(proximaConsulta);
        }

        @Test
        void rejeicaoSincronaNoEnvio() {
            Operacao op = solicitarNova().operacao();

            EventoOperacao e = unico(op.rejeitar("PARCELA_INDISPONIVEL", FaseRejeicao.ENVIO, 422, T1));

            assertEvento(e, TipoEvento.OPERACAO_REJEITADA, SOLICITADA, REJEITADA, OrigemEvento.CENTRAL);
            assertThat(e.detalhe()).containsEntry("httpStatus", 422)
                    .containsEntry("motivoRejeicao", "PARCELA_INDISPONIVEL").containsEntry("fase", "ENVIO");
            assertThat(op.dados().motivoRejeicao()).isEqualTo("PARCELA_INDISPONIVEL");
            assertThat(op.dados().proximaTentativaEm()).isNull();
        }

        @Test
        void reenviarVoltaParaSolicitadaZerandoTentativas() {
            Operacao op = emStatus(FALHA_ENVIO);

            EventoOperacao e = unico(op.reenviar(T1));

            assertEvento(e, TipoEvento.REENVIO_SOLICITADO, FALHA_ENVIO, SOLICITADA, OrigemEvento.USUARIO);
            assertThat(op.dados().tentativasEnvio()).isZero();
            assertThat(op.dados().proximaTentativaEm()).isEqualTo(T1);
        }
    }

    @Nested
    class Consulta {

        private Operacao pendenteAceitaEm(Instant quando) {
            Operacao op = solicitarNova().operacao();
            op.aceitarProtocolo("PROT-1", false, quando, quando, LIMITES_CONSULTA);
            return op;
        }

        @Test
        void consultaPendenteDentroDosLimitesNaoGeraEvento() {
            Operacao op = pendenteAceitaEm(T0);
            Instant proxima = T1.plusSeconds(3);

            assertThat(op.registrarConsultaPendente(proxima, T1, LIMITES_CONSULTA)).isEmpty();

            assertThat(op.dados().status()).isEqualTo(PENDENTE);
            assertThat(op.dados().tentativasConsulta()).isEqualTo(1);
            assertThat(op.dados().proximaTentativaEm()).isEqualTo(proxima);
        }

        @Test
        void consultaPendenteExpiraAoAtingirMaxTentativas() {
            Operacao op = pendenteAceitaEm(T0);
            op.registrarConsultaPendente(T1, T1, LIMITES_CONSULTA);
            op.registrarConsultaPendente(T1, T1, LIMITES_CONSULTA);

            EventoOperacao e = unico(op.registrarConsultaPendente(T1, T1, LIMITES_CONSULTA));

            assertEvento(e, TipoEvento.OPERACAO_EXPIRADA, PENDENTE, EXPIRADA, OrigemEvento.SISTEMA);
            assertThat(e.detalhe()).containsEntry("tentativas", 3)
                    .containsEntry("prazo", T0.plus(Duration.ofMinutes(10)));
            assertThat(op.dados().proximaTentativaEm()).isNull();
        }

        @Test
        void consultaPendenteExpiraDepoisDoPrazoMasNaoNoLimiteExato() {
            Operacao noLimite = pendenteAceitaEm(T0);
            Instant prazo = T0.plus(Duration.ofMinutes(10));
            assertThat(noLimite.registrarConsultaPendente(prazo, prazo, LIMITES_CONSULTA)).isEmpty();

            Operacao depois = pendenteAceitaEm(T0);
            EventoOperacao e = unico(depois.registrarConsultaPendente(prazo, prazo.plusMillis(1), LIMITES_CONSULTA));
            assertThat(e.tipo()).isEqualTo(TipoEvento.OPERACAO_EXPIRADA);
        }

        @Test
        void falhaDeConsultaGeraEventoSemTransicao() {
            Operacao op = pendenteAceitaEm(T0);

            EventoOperacao e = unico(op.registrarFalhaConsulta(ERRO_503, T1.plusSeconds(4), T1, LIMITES_CONSULTA));

            assertEvento(e, TipoEvento.CONSULTA_FALHOU, PENDENTE, PENDENTE, OrigemEvento.SISTEMA);
            assertThat(e.detalhe()).containsEntry("tentativa", 1)
                    .containsEntry("proximaTentativaEm", T1.plusSeconds(4)).containsKey("erro");
        }

        @Test
        void falhaDeConsultaQueEstouraOLimiteGeraDoisEventos() {
            Operacao op = pendenteAceitaEm(T0);
            op.registrarConsultaPendente(T1, T1, LIMITES_CONSULTA);
            op.registrarConsultaPendente(T1, T1, LIMITES_CONSULTA);

            List<EventoOperacao> eventos = op.registrarFalhaConsulta(ERRO_503, T1, T1, LIMITES_CONSULTA);

            assertThat(eventos).extracting(EventoOperacao::tipo)
                    .containsExactly(TipoEvento.CONSULTA_FALHOU, TipoEvento.OPERACAO_EXPIRADA);
            assertEvento(eventos.get(0), TipoEvento.CONSULTA_FALHOU, PENDENTE, PENDENTE, OrigemEvento.SISTEMA);
            assertEvento(eventos.get(1), TipoEvento.OPERACAO_EXPIRADA, PENDENTE, EXPIRADA, OrigemEvento.SISTEMA);
        }

        @Test
        void reconsultarVoltaParaPendenteComNovoPrazo() {
            Operacao op = emStatus(EXPIRADA);

            EventoOperacao e = unico(op.reconsultar(T1, LIMITES_CONSULTA));

            assertEvento(e, TipoEvento.RECONSULTA_SOLICITADA, EXPIRADA, PENDENTE, OrigemEvento.USUARIO);
            assertThat(op.dados().tentativasConsulta()).isZero();
            assertThat(op.dados().prazoConsultaAte()).isEqualTo(T1.plus(Duration.ofMinutes(10)));
            assertThat(op.dados().proximaTentativaEm()).isEqualTo(T1);
        }

        @Test
        void rejeicaoAssincronaNaConsulta() {
            Operacao op = pendenteAceitaEm(T0);

            EventoOperacao e = unico(op.rejeitar("MARGEM_CONSIGNAVEL_INSUFICIENTE", FaseRejeicao.CONSULTA, 200, T1));

            assertEvento(e, TipoEvento.OPERACAO_REJEITADA, PENDENTE, REJEITADA, OrigemEvento.CENTRAL);
            assertThat(e.detalhe()).containsEntry("fase", "CONSULTA");
        }

        @Test
        void confirmarEConcluir() {
            Operacao op = pendenteAceitaEm(T0);

            EventoOperacao confirmada = unico(op.confirmar(T1));
            EventoOperacao concluida = unico(op.concluir(T1));

            assertEvento(confirmada, TipoEvento.OPERACAO_CONFIRMADA, PENDENTE, CONFIRMADA, OrigemEvento.CENTRAL);
            assertThat(confirmada.detalhe()).containsEntry("httpStatus", 200).containsEntry("protocolo", "PROT-1");
            assertEvento(concluida, TipoEvento.CONTA_RECEBIMENTO_ATUALIZADA, CONFIRMADA, CONCLUIDA,
                    OrigemEvento.SISTEMA);
            assertThat(concluida.detalhe()).containsEntry("parcelas", List.of("PAR-1", "PAR-2"))
                    .containsEntry("contaMascarada", "*****-0");
            assertThat(op.dados().proximaTentativaEm()).isNull();
        }
    }

    @Test
    void requisicaoDuplicadaGeraEventoEmQualquerStatusSemMudarNada() {
        for (StatusOperacao s : StatusOperacao.values()) {
            Operacao op = emStatus(s);
            DadosOperacao antes = op.dados();

            EventoOperacao e = unico(op.registrarRequisicaoDuplicada("chave-1", T1));

            assertEvento(e, TipoEvento.REQUISICAO_DUPLICADA_IGNORADA, s, s, OrigemEvento.USUARIO);
            assertThat(e.detalhe()).containsEntry("idempotencyKey", "chave-1");
            assertThat(op.dados()).isEqualTo(antes);
        }
    }

    /** Ações do agregado e os status em que cada uma é permitida (03 + D19). */
    record Acao(String nome, Set<StatusOperacao> permitidaEm, Function<Operacao, List<EventoOperacao>> executar) {
        @Override
        public String toString() {
            return nome;
        }
    }

    static final List<Acao> ACOES = List.of(
            new Acao("registrarFalhaEnvio", EnumSet.of(SOLICITADA),
                    op -> op.registrarFalhaEnvio(ERRO_503, true, T1, T1, LIMITES_ENVIO)),
            new Acao("aceitarProtocolo", EnumSet.of(SOLICITADA),
                    op -> op.aceitarProtocolo("PROT-2", false, T1, T1, LIMITES_CONSULTA)),
            new Acao("rejeitar", EnumSet.of(SOLICITADA, PENDENTE),
                    op -> op.rejeitar("MOTIVO", FaseRejeicao.CONSULTA, 200, T1)),
            new Acao("registrarConsultaPendente", EnumSet.of(PENDENTE),
                    op -> op.registrarConsultaPendente(T1, T1, LIMITES_CONSULTA)),
            new Acao("registrarFalhaConsulta", EnumSet.of(PENDENTE),
                    op -> op.registrarFalhaConsulta(ERRO_503, T1, T1, LIMITES_CONSULTA)),
            new Acao("confirmar", EnumSet.of(PENDENTE), op -> op.confirmar(T1)),
            new Acao("concluir", EnumSet.of(CONFIRMADA), op -> op.concluir(T1)),
            new Acao("reenviar", EnumSet.of(FALHA_ENVIO), op -> op.reenviar(T1)),
            new Acao("reconsultar", EnumSet.of(EXPIRADA), op -> op.reconsultar(T1, LIMITES_CONSULTA)));

    static Stream<Arguments> acoesInvalidas() {
        List<Arguments> casos = new ArrayList<>();
        for (StatusOperacao s : StatusOperacao.values()) {
            for (Acao a : ACOES) {
                if (!a.permitidaEm().contains(s)) {
                    casos.add(Arguments.of(s, a));
                }
            }
        }
        return casos.stream();
    }

    /** U-02: ação inválida lança TransicaoInvalidaException e não altera NADA no agregado. */
    @ParameterizedTest(name = "{1} em {0}")
    @MethodSource("acoesInvalidas")
    void acaoInvalidaLancaExcecaoENaoAlteraOEstado(StatusOperacao status, Acao acao) {
        Operacao op = emStatus(status);
        DadosOperacao antes = op.dados();

        assertThatThrownBy(() -> acao.executar().apply(op))
                .isInstanceOf(TransicaoInvalidaException.class)
                .satisfies(ex -> assertThat(((TransicaoInvalidaException) ex).statusAtual()).isEqualTo(status));
        assertThat(op.dados()).isEqualTo(antes);
    }

    static Stream<Arguments> acoesValidas() {
        List<Arguments> casos = new ArrayList<>();
        for (Acao a : ACOES) {
            for (StatusOperacao s : a.permitidaEm()) {
                casos.add(Arguments.of(s, a));
            }
        }
        return casos.stream();
    }

    /** Toda ação permitida gera ao menos o registro coerente: status do evento = status do agregado. */
    @ParameterizedTest(name = "{1} em {0}")
    @MethodSource("acoesValidas")
    void acaoValidaDeixaOAgregadoNoStatusNovoDoUltimoEvento(StatusOperacao status, Acao acao) {
        Operacao op = emStatus(status);

        List<EventoOperacao> eventos = acao.executar().apply(op);

        StatusOperacao esperado = eventos.isEmpty() ? status : eventos.getLast().statusNovo();
        assertThat(op.dados().status()).isEqualTo(esperado);
        eventos.forEach(e -> assertThat(e.ocorridoEm()).isEqualTo(T1));
        assertThat(op.dados().atualizadaEm()).isEqualTo(T1);
    }
}

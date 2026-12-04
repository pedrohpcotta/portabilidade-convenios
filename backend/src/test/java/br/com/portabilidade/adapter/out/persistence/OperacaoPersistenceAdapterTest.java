package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.domain.operacao.EventoRegistrado;
import br.com.portabilidade.application.port.out.UnicidadeVioladaException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.ErroIntegracao;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.FaseRejeicao;
import br.com.portabilidade.domain.operacao.OperacaoCriada;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.OrigemEvento;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import br.com.portabilidade.domain.operacao.TipoEvento;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;

/** T2.4 — ida e volta domínio↔JPA, lock otimista, uk_parcela_ativa e a trilha de eventos. */
class OperacaoPersistenceAdapterTest extends PersistenciaTestBase {

    @Autowired
    private OperacaoRepositoryPort operacoes;

    @Autowired
    private EventoRepositoryPort eventos;

    private Operacao salvar(Operacao op) {
        return tx.execute(s -> operacoes.salvar(op));
    }

    private Operacao buscar(UUID id) {
        return tx.execute(s -> operacoes.buscarPorId(id).orElseThrow());
    }

    @Test
    void mesmaIdempotencyKeyViraUnicidadeVioladaDeIdempotencyKey() {
        Operacao primeira = Operacao.solicitar(UUID.randomUUID(), "chave-repetida", "a".repeat(64), "123",
                List.of(parcela("PAR-1")), "NOVA-CREDORA-SA", CONTA, T0).operacao();
        Operacao segunda = Operacao.solicitar(UUID.randomUUID(), "chave-repetida", "a".repeat(64), "123",
                List.of(parcela("PAR-2")), "NOVA-CREDORA-SA", CONTA, T0).operacao();
        salvar(primeira);

        assertThatThrownBy(() -> salvar(segunda)).isInstanceOfSatisfying(UnicidadeVioladaException.class,
                e -> assertThat(e.restricao()).isEqualTo(UnicidadeVioladaException.Restricao.IDEMPOTENCY_KEY));
        Optional<Operacao> naoGravada = tx.execute(s -> operacoes.buscarPorId(segunda.id()));
        assertThat(naoGravada).isEmpty();
    }

    @Test
    void constraintSemTraducaoSaiComoAExcecaoOriginal() {
        Operacao a = salvar(solicitar("PAR-1").operacao());
        Operacao b = salvar(solicitar("PAR-2").operacao());
        a.aceitarProtocolo("PROT-IGUAL", false, T1, T1, LIMITES_CONSULTA);
        b.aceitarProtocolo("PROT-IGUAL", false, T1, T1, LIMITES_CONSULTA);
        salvar(a);

        assertThatThrownBy(() -> salvar(b)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_operacao_protocolo");
    }

    @Test
    void deveListarOsEventosRegistradosComIdSequencial() {
        OperacaoCriada criada = solicitar("PAR-1");
        salvar(criada.operacao());
        tx.executeWithoutResult(s -> eventos.anexar(criada.operacao().id(), criada.eventos()));
        tx.executeWithoutResult(s -> eventos.anexar(criada.operacao().id(),
                criada.operacao().registrarRequisicaoDuplicada("k", T1)));

        List<EventoRegistrado> registrados = tx.execute(s -> eventos.listarRegistrados(criada.operacao().id()));

        assertThat(registrados).extracting(r -> r.evento().tipo())
                .containsExactly(TipoEvento.OPERACAO_SOLICITADA, TipoEvento.REQUISICAO_DUPLICADA_IGNORADA);
        assertThat(registrados.get(1).id()).isGreaterThan(registrados.get(0).id());
        assertThat(registrados.get(0).evento()).isEqualTo(
                tx.execute(s -> eventos.listarPorOperacao(criada.operacao().id())).get(0));
    }

    @Test
    void deveSalvarEReconstituirTodosOsCamposDaOperacaoNova() {
        Operacao nova = solicitar("PAR-1", "PAR-2").operacao();

        Operacao salva = salvar(nova);

        assertThat(salva.dados()).isEqualTo(nova.dados());
        assertThat(buscar(nova.id()).dados()).isEqualTo(nova.dados());
        Optional<Operacao> porChave = tx.execute(s -> operacoes.buscarPorIdempotencyKey(nova.dados().idempotencyKey()));
        Optional<Operacao> inexistente = tx.execute(s -> operacoes.buscarPorId(UUID.randomUUID()));
        assertThat(porChave).hasValueSatisfying(op -> assertThat(op.id()).isEqualTo(nova.id()));
        assertThat(inexistente).isEmpty();
    }

    @Test
    void deveAtualizarOEstadoEIncrementarAVersao() {
        Operacao nova = salvar(solicitar("PAR-1").operacao());
        Operacao carregada = buscar(nova.id());
        carregada.aceitarProtocolo("PROT-1", false, T1, T1, LIMITES_CONSULTA);
        carregada.registrarFalhaConsulta(new ErroIntegracao("CENTRAL_TIMEOUT", null, "timeout"), T1.plusSeconds(2),
                T1, LIMITES_CONSULTA);

        Operacao salva = salvar(carregada);

        DadosOperacao d = buscar(nova.id()).dados();
        assertThat(d.version()).isEqualTo(1);
        assertThat(salva.dados().version()).isEqualTo(1);
        assertThat(d.status()).isEqualTo(StatusOperacao.PENDENTE);
        assertThat(d.protocolo()).isEqualTo("PROT-1");
        assertThat(d.tentativasConsulta()).isEqualTo(1);
        assertThat(d.prazoConsultaAte()).isEqualTo(T1.plus(LIMITES_CONSULTA.prazoMaximo()));
        assertThat(d).usingRecursiveComparison().ignoringFields("version").isEqualTo(carregada.dados());
    }

    @Test
    void versaoVelhaDeveFalharComLockOtimista() {
        Operacao nova = salvar(solicitar("PAR-1").operacao());
        Operacao a = buscar(nova.id());
        Operacao b = buscar(nova.id());
        a.aceitarProtocolo("PROT-1", false, T1, T1, LIMITES_CONSULTA);
        salvar(a);

        b.rejeitar("PARCELA_INDISPONIVEL", FaseRejeicao.ENVIO, 422, T1);

        assertThatThrownBy(() -> salvar(b)).isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(buscar(nova.id()).status()).isEqualTo(StatusOperacao.PENDENTE);
    }

    @Test
    void parcelaNaoPodeEstarEmDuasOperacoesAtivas() {
        salvar(solicitar("PAR-1", "PAR-2").operacao());
        Operacao concorrente = solicitar("PAR-3", "PAR-2").operacao();

        // D30/D32: o adapter identifica uk_parcela_ativa pelo nome e traduz para a exceção da aplicação.
        assertThatThrownBy(() -> salvar(concorrente)).isInstanceOfSatisfying(UnicidadeVioladaException.class,
                e -> assertThat(e.restricao()).isEqualTo(UnicidadeVioladaException.Restricao.PARCELA_ATIVA));
        Optional<Operacao> naoGravada = tx.execute(s -> operacoes.buscarPorId(concorrente.id()));
        assertThat(naoGravada).isEmpty();
    }

    @Test
    void rejeitarLiberaAsParcelasParaOutraOperacao() {
        Operacao primeira = salvar(solicitar("PAR-1", "PAR-2").operacao());
        Operacao carregada = buscar(primeira.id());
        carregada.rejeitar("PARCELA_INDISPONIVEL", FaseRejeicao.ENVIO, 422, T1);
        salvar(carregada);

        Operacao segunda = salvar(solicitar("PAR-2").operacao());

        assertThat(jdbc.queryForList("select ativa from operacao_parcela where operacao_id = ? order by parcela_id",
                Boolean.class, primeira.id())).containsExactly(false, false);
        assertThat(jdbc.queryForObject("select ativa from operacao_parcela where operacao_id = ?", Boolean.class,
                segunda.id())).isTrue();
    }

    @Test
    void deveAnexarEListarATrilhaEmOrdemComODetalheEmJson() {
        OperacaoCriada criada = solicitar("PAR-1", "PAR-2");
        Operacao op = salvar(criada.operacao());
        tx.executeWithoutResult(s -> eventos.anexar(op.id(), criada.eventos()));
        Operacao carregada = buscar(op.id());
        List<EventoOperacao> novos = new java.util.ArrayList<>();
        novos.addAll(carregada.registrarFalhaEnvio(new ErroIntegracao("CENTRAL_INDISPONIVEL", 503, "fora"), true,
                T1.plusSeconds(1), T1, LIMITES_ENVIO));
        novos.addAll(carregada.aceitarProtocolo("PROT-1", true, T1.plusSeconds(2), T1, LIMITES_CONSULTA));
        tx.executeWithoutResult(s -> {
            operacoes.salvar(carregada);
            eventos.anexar(op.id(), novos);
        });

        List<EventoOperacao> trilha = tx.execute(s -> eventos.listarPorOperacao(op.id()));

        assertThat(trilha).extracting(EventoOperacao::tipo).containsExactly(TipoEvento.OPERACAO_SOLICITADA,
                TipoEvento.ENVIO_TENTATIVA_FALHOU, TipoEvento.ENVIO_ACEITO);
        assertThat(trilha).extracting(EventoOperacao::statusAnterior)
                .containsExactly(null, StatusOperacao.SOLICITADA, StatusOperacao.SOLICITADA);
        assertThat(trilha).extracting(EventoOperacao::statusNovo)
                .containsExactly(StatusOperacao.SOLICITADA, StatusOperacao.SOLICITADA, StatusOperacao.PENDENTE);
        assertThat(trilha).extracting(EventoOperacao::origem)
                .containsExactly(OrigemEvento.USUARIO, OrigemEvento.SISTEMA, OrigemEvento.CENTRAL);
        assertThat(trilha).extracting(EventoOperacao::ocorridoEm).containsExactly(T0, T1, T1);
        assertThat(trilha.get(0).detalhe()).containsEntry("parcelas", List.of("PAR-1", "PAR-2"))
                .containsEntry("valorTotal", new BigDecimal("700.50")).containsEntry("contaMascarada", "*****-0");
        assertThat(trilha.get(1).detalhe()).containsEntry("tentativa", 1)
                .containsEntry("proximaTentativaEm", T1.plusSeconds(1).toString());
        assertThat(trilha.get(2).detalhe()).containsEntry("replay", true).containsEntry("protocolo", "PROT-1");
        assertThat(jdbc.queryForObject("select detalhe->>'contaMascarada' from operacao_evento where tipo = ?",
                String.class, "OPERACAO_SOLICITADA")).isEqualTo("*****-0");
    }
}

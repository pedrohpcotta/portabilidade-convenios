package br.com.portabilidade.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.ErroIntegracao;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.FaseRejeicao;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.OperacaoCriada;
import br.com.portabilidade.support.InvarianteAuditoria;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

/** I-22 (trigger append-only) e I-23 base (todo status persistido tem evento correspondente). */
class AuditoriaPersistenciaTest extends PersistenciaTestBase {

    @Autowired
    private OperacaoRepositoryPort operacoes;

    @Autowired
    private EventoRepositoryPort eventos;

    private UUID criar(String... parcelas) {
        OperacaoCriada criada = solicitar(parcelas);
        tx.executeWithoutResult(s -> {
            operacoes.salvar(criada.operacao());
            eventos.anexar(criada.operacao().id(), criada.eventos());
        });
        return criada.operacao().id();
    }

    /** Um passo de use case: carrega, executa o comportamento, salva e anexa os eventos na MESMA transação. */
    private void passo(UUID id, BiFunction<Operacao, Void, List<EventoOperacao>> acao) {
        tx.executeWithoutResult(s -> {
            Operacao op = operacoes.buscarPorId(id).orElseThrow();
            List<EventoOperacao> gerados = acao.apply(op, null);
            operacoes.salvar(op);
            eventos.anexar(id, gerados);
        });
    }

    // ---- I-22 -------------------------------------------------------------------------------------------------

    @Test
    void updateNaTrilhaELancaExcecaoDoTrigger() {
        UUID id = criar("PAR-1");

        assertThatThrownBy(() -> jdbc.update("update operacao_evento set tipo = 'ADULTERADO' where operacao_id = ?",
                id)).isInstanceOf(DataAccessException.class).hasMessageContaining("append-only")
                .hasMessageContaining("UPDATE");
        assertThat(jdbc.queryForObject("select tipo from operacao_evento where operacao_id = ?", String.class, id))
                .isEqualTo("OPERACAO_SOLICITADA");
    }

    @Test
    void deleteNaTrilhaELancaExcecaoDoTrigger() {
        UUID id = criar("PAR-1");

        assertThatThrownBy(() -> jdbc.update("delete from operacao_evento where operacao_id = ?", id))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only")
                .hasMessageContaining("DELETE");
        assertThat(jdbc.queryForObject("select count(*) from operacao_evento where operacao_id = ?", Integer.class,
                id)).isEqualTo(1);
    }

    // ---- I-23 (base) ------------------------------------------------------------------------------------------

    @Test
    void fluxoFelizPersistidoMantemAInvariante() {
        UUID id = criar("PAR-1", "PAR-2");
        ErroIntegracao erro = new ErroIntegracao("CENTRAL_INDISPONIVEL", 503, "fora");
        passo(id, (op, x) -> op.registrarFalhaEnvio(erro, true, T1, T1, LIMITES_ENVIO));
        passo(id, (op, x) -> op.aceitarProtocolo("PROT-1", false, T1, T1, LIMITES_CONSULTA));
        passo(id, (op, x) -> op.registrarConsultaPendente(T1.plusSeconds(2), T1, LIMITES_CONSULTA));
        passo(id, (op, x) -> op.confirmar(T1));
        passo(id, (op, x) -> op.concluir(T1));

        List<Map<String, Object>> trilha = InvarianteAuditoria.verificar(jdbc, id);

        assertThat(trilha).extracting(e -> e.get("tipo")).containsExactly("OPERACAO_SOLICITADA",
                "ENVIO_TENTATIVA_FALHOU", "ENVIO_ACEITO", "OPERACAO_CONFIRMADA", "CONTA_RECEBIMENTO_ATUALIZADA");
    }

    @Test
    void rejeicaoEExpiracaoComReconsultaMantemAInvariante() {
        UUID rejeitada = criar("PAR-1");
        passo(rejeitada, (op, x) -> op.rejeitar("PARCELA_INDISPONIVEL", FaseRejeicao.ENVIO, 422, T1));
        InvarianteAuditoria.verificar(jdbc, rejeitada);

        UUID expirada = criar("PAR-2");
        passo(expirada, (op, x) -> op.aceitarProtocolo("PROT-2", false, T1, T1, LIMITES_CONSULTA));
        passo(expirada, (op, x) -> op.registrarConsultaPendente(T1, T1.plus(LIMITES_CONSULTA.prazoMaximo())
                .plusSeconds(1), LIMITES_CONSULTA));
        passo(expirada, (op, x) -> op.reconsultar(T1, LIMITES_CONSULTA));

        assertThat(InvarianteAuditoria.verificar(jdbc, expirada)).extracting(e -> e.get("tipo"))
                .containsExactly("OPERACAO_SOLICITADA", "ENVIO_ACEITO", "OPERACAO_EXPIRADA",
                        "RECONSULTA_SOLICITADA");
    }

    @Test
    void invarianteAcusaStatusPersistidoSemEvento() {
        UUID id = criar("PAR-1");
        tx.executeWithoutResult(s -> {
            Operacao op = operacoes.buscarPorId(id).orElseThrow();
            op.aceitarProtocolo("PROT-1", false, T1, T1, LIMITES_CONSULTA);
            operacoes.salvar(op); // eventos "esquecidos" de propósito
        });

        assertThatThrownBy(() -> InvarianteAuditoria.verificar(jdbc, id)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("status persistido sem evento correspondente");
    }
}

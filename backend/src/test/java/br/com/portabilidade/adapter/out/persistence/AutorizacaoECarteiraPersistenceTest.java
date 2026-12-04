package br.com.portabilidade.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.portabilidade.application.port.out.AutorizacaoRepositoryPort;
import br.com.portabilidade.application.port.out.CarteiraRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.application.port.out.UnicidadeVioladaException;
import br.com.portabilidade.domain.autorizacao.Autorizacao;
import br.com.portabilidade.domain.autorizacao.StatusAutorizacao;
import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import br.com.portabilidade.domain.operacao.Operacao;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/** T2.4 — adapters de autorização (único por beneficiário+convênio) e carteira (parcela única). */
class AutorizacaoECarteiraPersistenceTest extends PersistenciaTestBase {

    @Autowired
    private AutorizacaoRepositoryPort autorizacoes;

    @Autowired
    private CarteiraRepositoryPort carteira;

    @Autowired
    private OperacaoRepositoryPort operacoes;

    private static Autorizacao autorizacao(String beneficiario, String convenio) {
        return new Autorizacao(UUID.randomUUID(), beneficiario, convenio, "AUT-" + convenio, "v1", T0, "WEB",
                StatusAutorizacao.ATIVA);
    }

    @Test
    void deveSalvarEBuscarAutorizacoes() {
        Autorizacao a = autorizacao("123", "CONV-001");
        tx.execute(s -> autorizacoes.salvar(a));
        tx.execute(s -> autorizacoes.salvar(autorizacao("123", "CONV-002")));

        Optional<Autorizacao> encontrada = tx.execute(s -> autorizacoes.buscar("123", "CONV-001"));
        Optional<Autorizacao> ausente = tx.execute(s -> autorizacoes.buscar("123", "CONV-003"));
        List<Autorizacao> doBeneficiario = tx.execute(s -> autorizacoes.listarPorBeneficiario("123"));
        assertThat(encontrada).contains(a);
        assertThat(ausente).isEmpty();
        assertThat(doBeneficiario).extracting(Autorizacao::convenioId)
                .containsExactlyInAnyOrder("CONV-001", "CONV-002");
    }

    @Test
    void autorizacaoEUnicaPorBeneficiarioEConvenio() {
        tx.execute(s -> autorizacoes.salvar(autorizacao("123", "CONV-001")));

        // D30/D32: o adapter identifica uk_autorizacao pelo nome e traduz para a exceção da aplicação.
        assertThatThrownBy(() -> tx.execute(s -> autorizacoes.salvar(autorizacao("123", "CONV-001"))))
                .isInstanceOfSatisfying(UnicidadeVioladaException.class,
                        e -> assertThat(e.restricao()).isEqualTo(UnicidadeVioladaException.Restricao.AUTORIZACAO));
    }

    @Test
    void deveIncluirEListarACarteiraComParcelaUnica() {
        Operacao op = tx.execute(s -> operacoes.salvar(solicitar("PAR-1").operacao()));
        CarteiraRecebivel item = new CarteiraRecebivel(UUID.randomUUID(), "PAR-1", op.id(), "12345678900",
                "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-01-05"), CONTA, T1);
        tx.executeWithoutResult(s -> carteira.incluir(List.of(item)));

        List<CarteiraRecebivel> itens = tx.execute(s -> carteira.listarPorBeneficiario("12345678900"));
        assertThat(itens).containsExactly(item);
        CarteiraRecebivel duplicada = new CarteiraRecebivel(UUID.randomUUID(), "PAR-1", op.id(), "12345678900",
                "CONV-001", new BigDecimal("350.25"), LocalDate.parse("2027-01-05"), CONTA, T1);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> carteira.incluir(List.of(duplicada))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}

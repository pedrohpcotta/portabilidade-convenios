package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.erro.AutorizacaoAusenteException;
import br.com.portabilidade.application.port.out.AutorizacaoRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import br.com.portabilidade.application.port.out.central.ParcelaCentral;
import br.com.portabilidade.domain.agenda.Elegibilidade;
import br.com.portabilidade.domain.agenda.MotivoInelegibilidade;
import br.com.portabilidade.domain.agenda.Parcela;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Elegibilidade da agenda (CA-02.1 e CA-02.3), compartilhada pela consulta da agenda e pela criação da operação:
 * exige autorização local (sem ela a Central nem é chamada), lê a agenda ao vivo na Central (fora de transação) e
 * cruza com as reservas locais. "Hoje" é a data de negócio em {@code app.zone}.
 */
@Component
class AvaliacaoAgenda {

    private final AutorizacaoRepositoryPort autorizacoes;
    private final CentralConveniosPort central;
    private final OperacaoRepositoryPort operacoes;
    private final Clock clock;
    private final ZoneId zona;

    AvaliacaoAgenda(AutorizacaoRepositoryPort autorizacoes, CentralConveniosPort central,
                    OperacaoRepositoryPort operacoes, Clock clock, ConfiguracaoAplicacao config) {
        this.autorizacoes = autorizacoes;
        this.central = central;
        this.operacoes = operacoes;
        this.clock = clock;
        this.zona = config.zona();
    }

    record ParcelaAvaliada(ParcelaCentral parcela, Optional<MotivoInelegibilidade> motivo) {

        boolean elegivel() {
            return motivo.isEmpty();
        }
    }

    record Avaliacao(Instant consultadaEm, List<ParcelaAvaliada> parcelas) {
    }

    /** Lança {@link AutorizacaoAusenteException} sem autorização local e as falhas da Central como vierem. */
    void exigirAutorizacao(String beneficiarioId) {
        if (autorizacoes.listarPorBeneficiario(beneficiarioId).isEmpty()) {
            throw new AutorizacaoAusenteException();
        }
    }

    Avaliacao avaliar(String beneficiarioId) {
        exigirAutorizacao(beneficiarioId);
        List<ParcelaCentral> agenda = central.consultarAgenda(beneficiarioId);
        Set<String> reservadas = operacoes.parcelasReservadas(agenda.stream().map(ParcelaCentral::parcelaId).toList());
        Instant agora = clock.instant();
        LocalDate hoje = Elegibilidade.hoje(agora, zona);
        List<ParcelaAvaliada> avaliadas = agenda.stream()
                .map(p -> new ParcelaAvaliada(p, Elegibilidade.avaliar(paraDominio(p), hoje,
                        reservadas.contains(p.parcelaId()))))
                .toList();
        return new Avaliacao(agora, avaliadas);
    }

    private static Parcela paraDominio(ParcelaCentral p) {
        return new Parcela(p.parcelaId(), p.convenioId(), null, p.valor(), p.dataDesconto(), p.status(),
                p.credorAtual());
    }
}

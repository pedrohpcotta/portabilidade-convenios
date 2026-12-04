package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.port.out.CarteiraRepositoryPort;
import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.EventoOperacao;
import br.com.portabilidade.domain.operacao.Operacao;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * RF-07: inclui as parcelas da operação {@code CONFIRMADA} na carteira e a leva a {@code CONCLUIDA}. Roda dentro da
 * transação de quem chama (a consulta, 06 §2): se a carteira falhar, a confirmação também é desfeita.
 */
@Component
public class ConcluirOperacaoUseCase {

    private final CarteiraRepositoryPort carteira;

    ConcluirOperacaoUseCase(CarteiraRepositoryPort carteira) {
        this.carteira = carteira;
    }

    List<EventoOperacao> concluir(Operacao operacao, Instant agora) {
        DadosOperacao d = operacao.dados();
        carteira.incluir(d.parcelas().stream().map(p -> new CarteiraRecebivel(UUID.randomUUID(), p.parcelaId(),
                d.id(), d.beneficiarioId(), p.convenioId(), p.valor(), p.dataDesconto(), d.contaRecebimento(),
                agora)).toList());
        return operacao.concluir(agora);
    }
}

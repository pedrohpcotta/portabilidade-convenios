package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.erro.DadosInvalidosException;
import br.com.portabilidade.application.erro.OperacaoNaoEncontradaException;
import br.com.portabilidade.application.port.in.ConsultarOperacoes;
import br.com.portabilidade.application.port.in.FiltroOperacoes;
import br.com.portabilidade.application.port.in.OperacaoDetalhada;
import br.com.portabilidade.application.port.in.Pagina;
import br.com.portabilidade.application.port.out.CarteiraRepositoryPort;
import br.com.portabilidade.application.port.out.EventoRepositoryPort;
import br.com.portabilidade.application.port.out.OperacaoRepositoryPort;
import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import br.com.portabilidade.domain.operacao.EventoRegistrado;
import br.com.portabilidade.domain.operacao.Operacao;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Leituras do painel, do detalhe e da carteira. Só leitura: cada port abre a própria transação readOnly. */
@Service
public class ConsultarOperacoesUseCase implements ConsultarOperacoes {

    private final OperacaoRepositoryPort operacoes;
    private final EventoRepositoryPort eventos;
    private final CarteiraRepositoryPort carteira;

    ConsultarOperacoesUseCase(OperacaoRepositoryPort operacoes, EventoRepositoryPort eventos,
                              CarteiraRepositoryPort carteira) {
        this.operacoes = operacoes;
        this.eventos = eventos;
        this.carteira = carteira;
    }

    @Override
    public Pagina<Operacao> listar(FiltroOperacoes filtro, int pagina, int tamanho) {
        if (pagina < 0) {
            throw new DadosInvalidosException("page", "deve ser maior ou igual a 0");
        }
        if (tamanho < 1 || tamanho > TAMANHO_MAXIMO) {
            throw new DadosInvalidosException("size", "deve estar entre 1 e " + TAMANHO_MAXIMO);
        }
        return operacoes.listar(filtro, pagina, tamanho);
    }

    @Override
    public OperacaoDetalhada detalhar(UUID id) {
        Operacao operacao = operacoes.buscarPorId(id).orElseThrow(() -> new OperacaoNaoEncontradaException(id));
        return new OperacaoDetalhada(operacao, eventos.listarRegistrados(id));
    }

    @Override
    public List<EventoRegistrado> eventos(UUID id) {
        if (operacoes.buscarPorId(id).isEmpty()) {
            throw new OperacaoNaoEncontradaException(id);
        }
        return eventos.listarRegistrados(id);
    }

    @Override
    public List<CarteiraRecebivel> carteira(String beneficiarioId) {
        return carteira.listarPorBeneficiario(beneficiarioId);
    }
}

package br.com.portabilidade.application.port.in;

import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import br.com.portabilidade.domain.operacao.EventoRegistrado;
import br.com.portabilidade.domain.operacao.Operacao;
import java.util.List;
import java.util.UUID;

/** Painel de auditoria (RF-08), detalhe com a trilha (RF-04, RF-05) e carteira (RF-07). */
public interface ConsultarOperacoes {

    int TAMANHO_PADRAO = 20;
    int TAMANHO_MAXIMO = 100;

    /** Ordenado por {@code criadaEm} desc (CA-08.1, D38). Página ou tamanho fora dos limites → {@code VALIDACAO}. */
    Pagina<Operacao> listar(FiltroOperacoes filtro, int pagina, int tamanho);

    OperacaoDetalhada detalhar(UUID id);

    List<EventoRegistrado> eventos(UUID id);

    List<CarteiraRecebivel> carteira(String beneficiarioId);
}

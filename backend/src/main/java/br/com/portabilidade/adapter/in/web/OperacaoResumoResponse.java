package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.application.port.in.Pagina;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.StatusExibicao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Linha do painel de auditoria (CA-08.2). */
record OperacaoResumoResponse(UUID id, String beneficiarioId, int quantidadeParcelas, BigDecimal valorTotal,
                              StatusOperacao status, StatusExibicao statusExibicao, String protocolo,
                              Instant criadaEm, Instant atualizadaEm) {

    static OperacaoResumoResponse de(Operacao operacao) {
        DadosOperacao d = operacao.dados();
        return new OperacaoResumoResponse(d.id(), d.beneficiarioId(), d.parcelas().size(), operacao.valorTotal(),
                d.status(), d.status().exibicao(), d.protocolo(), d.criadaEm(), d.atualizadaEm());
    }

    /** Página no formato da spec 05: {@code content, page, size, totalElements, totalPages}. */
    record PaginaResponse(List<OperacaoResumoResponse> content, int page, int size, long totalElements,
                          int totalPages) {

        static PaginaResponse de(Pagina<Operacao> p) {
            return new PaginaResponse(p.conteudo().stream().map(OperacaoResumoResponse::de).toList(), p.pagina(),
                    p.tamanho(), p.totalElementos(), p.totalPaginas());
        }
    }
}

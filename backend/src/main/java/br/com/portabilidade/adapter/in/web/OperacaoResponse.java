package br.com.portabilidade.adapter.in.web;

import br.com.portabilidade.application.port.in.OperacaoDetalhada;
import br.com.portabilidade.domain.operacao.AcaoOperacao;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.EventoRegistrado;
import br.com.portabilidade.domain.operacao.OrigemEvento;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;
import br.com.portabilidade.domain.operacao.StatusExibicao;
import br.com.portabilidade.domain.operacao.StatusOperacao;
import br.com.portabilidade.domain.operacao.TipoEvento;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * {@code OperacaoResponse} da spec 05. {@code statusExibicao}, {@code terminal} e {@code acoesDisponiveis} vêm do
 * {@link StatusOperacao} (lugar único dessas regras); a conta sai só mascarada.
 */
record OperacaoResponse(UUID id, String beneficiarioId, String credorCessionario, StatusOperacao status,
                        StatusExibicao statusExibicao, boolean terminal, String protocolo, String motivoRejeicao,
                        ContaRecebimentoResponse contaRecebimento, List<ParcelaResponse> parcelas,
                        BigDecimal valorTotal, int tentativasEnvio, int tentativasConsulta,
                        Instant proximaTentativaEm, List<AcaoOperacao> acoesDisponiveis, Instant criadaEm,
                        Instant atualizadaEm, List<EventoResponse> eventos) {

    record ContaRecebimentoResponse(String banco, String agencia, String contaMascarada) {

        static ContaRecebimentoResponse de(ContaRecebimento conta) {
            return new ContaRecebimentoResponse(conta.banco(), conta.agencia(), conta.mascarada());
        }
    }

    record ParcelaResponse(String parcelaId, String convenioId, BigDecimal valor, LocalDate dataDesconto) {

        static ParcelaResponse de(ParcelaOperacao p) {
            return new ParcelaResponse(p.parcelaId(), p.convenioId(), p.valor(), p.dataDesconto());
        }
    }

    record EventoResponse(long id, TipoEvento tipo, StatusOperacao statusAnterior, StatusOperacao statusNovo,
                          OrigemEvento origem, Map<String, Object> detalhe, Instant ocorridoEm) {

        static EventoResponse de(EventoRegistrado r) {
            return new EventoResponse(r.id(), r.evento().tipo(), r.evento().statusAnterior(), r.evento().statusNovo(),
                    r.evento().origem(), r.evento().detalhe(), r.evento().ocorridoEm());
        }
    }

    static OperacaoResponse de(OperacaoDetalhada detalhada) {
        DadosOperacao d = detalhada.operacao().dados();
        StatusOperacao s = d.status();
        return new OperacaoResponse(d.id(), d.beneficiarioId(), d.credorCessionario(), s, s.exibicao(),
                s.terminalParaPolling(), d.protocolo(), d.motivoRejeicao(),
                ContaRecebimentoResponse.de(d.contaRecebimento()),
                d.parcelas().stream().map(ParcelaResponse::de).toList(), detalhada.operacao().valorTotal(),
                d.tentativasEnvio(), d.tentativasConsulta(), d.proximaTentativaEm(),
                s.acoesDisponiveis().stream().sorted().toList(), d.criadaEm(), d.atualizadaEm(),
                detalhada.eventos().stream().map(EventoResponse::de).toList());
    }
}

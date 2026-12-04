package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.domain.operacao.ContaRecebimento;
import br.com.portabilidade.domain.operacao.DadosOperacao;
import br.com.portabilidade.domain.operacao.Operacao;
import br.com.portabilidade.domain.operacao.ParcelaOperacao;

/**
 * Domínio ↔ JPA da operação. O domínio não conhece JPA: o mapper copia os campos via {@link DadosOperacao} e
 * deriva {@code ativa} do status (D21). Campos imutáveis só são escritos na criação.
 */
final class OperacaoMapper {

    private OperacaoMapper() {
    }

    static OperacaoEntity nova(DadosOperacao d) {
        OperacaoEntity e = new OperacaoEntity();
        e.id = d.id();
        e.idempotencyKey = d.idempotencyKey();
        e.requestHash = d.requestHash();
        e.beneficiarioId = d.beneficiarioId();
        e.credorCessionario = d.credorCessionario();
        e.contaBanco = d.contaRecebimento().banco();
        e.contaAgencia = d.contaRecebimento().agencia();
        e.contaNumero = d.contaRecebimento().conta();
        e.criadaEm = d.criadaEm();
        for (ParcelaOperacao p : d.parcelas()) {
            OperacaoParcelaEntity pe = new OperacaoParcelaEntity();
            pe.id = new OperacaoParcelaId(d.id(), p.parcelaId());
            pe.operacao = e;
            pe.convenioId = p.convenioId();
            pe.valor = p.valor();
            pe.dataDesconto = p.dataDesconto();
            e.parcelas.add(pe);
        }
        atualizar(e, d);
        return e;
    }

    /** Copia só o que muda ao longo da vida da operação. */
    static void atualizar(OperacaoEntity e, DadosOperacao d) {
        e.protocolo = d.protocolo();
        e.status = d.status();
        e.motivoRejeicao = d.motivoRejeicao();
        e.tentativasEnvio = d.tentativasEnvio();
        e.tentativasConsulta = d.tentativasConsulta();
        e.proximaTentativaEm = d.proximaTentativaEm();
        e.prazoConsultaAte = d.prazoConsultaAte();
        e.atualizadaEm = d.atualizadaEm();
        boolean ativa = d.status().reservaParcelas();
        e.parcelas.forEach(p -> p.ativa = ativa);
    }

    static Operacao paraDominio(OperacaoEntity e) {
        return Operacao.reconstituir(new DadosOperacao(e.id, e.idempotencyKey, e.requestHash, e.beneficiarioId,
                e.parcelas.stream()
                        .map(p -> new ParcelaOperacao(p.id.parcelaId, p.convenioId, p.valor, p.dataDesconto))
                        .toList(),
                e.credorCessionario, new ContaRecebimento(e.contaBanco, e.contaAgencia, e.contaNumero),
                e.protocolo, e.status, e.motivoRejeicao, e.tentativasEnvio, e.tentativasConsulta,
                e.proximaTentativaEm, e.prazoConsultaAte, e.criadaEm, e.atualizadaEm,
                e.version == null ? 0 : e.version));
    }
}

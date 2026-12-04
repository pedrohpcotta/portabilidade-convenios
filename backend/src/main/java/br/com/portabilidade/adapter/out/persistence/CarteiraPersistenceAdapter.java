package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.application.port.out.CarteiraRepositoryPort;
import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import br.com.portabilidade.domain.operacao.ContaRecebimento;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class CarteiraPersistenceAdapter implements CarteiraRepositoryPort {

    private final CarteiraRecebivelJpaRepository repository;

    CarteiraPersistenceAdapter(CarteiraRecebivelJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void incluir(List<CarteiraRecebivel> itens) {
        repository.saveAllAndFlush(itens.stream().map(CarteiraPersistenceAdapter::paraEntidade).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarteiraRecebivel> listarPorBeneficiario(String beneficiarioId) {
        return repository.findByBeneficiarioIdOrderByIncluidaEmAscParcelaIdAsc(beneficiarioId).stream()
                .map(CarteiraPersistenceAdapter::paraDominio).toList();
    }

    private static CarteiraRecebivelEntity paraEntidade(CarteiraRecebivel c) {
        CarteiraRecebivelEntity e = new CarteiraRecebivelEntity();
        e.id = c.id();
        e.parcelaId = c.parcelaId();
        e.operacaoId = c.operacaoId();
        e.beneficiarioId = c.beneficiarioId();
        e.convenioId = c.convenioId();
        e.valor = c.valor();
        e.dataDesconto = c.dataDesconto();
        e.contaBanco = c.conta().banco();
        e.contaAgencia = c.conta().agencia();
        e.contaNumero = c.conta().conta();
        e.incluidaEm = c.incluidaEm();
        return e;
    }

    private static CarteiraRecebivel paraDominio(CarteiraRecebivelEntity e) {
        return new CarteiraRecebivel(e.id, e.parcelaId, e.operacaoId, e.beneficiarioId, e.convenioId, e.valor,
                e.dataDesconto, new ContaRecebimento(e.contaBanco, e.contaAgencia, e.contaNumero), e.incluidaEm);
    }
}

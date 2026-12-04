package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.application.port.out.AutorizacaoRepositoryPort;
import br.com.portabilidade.domain.autorizacao.Autorizacao;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Violação de {@code uk_autorizacao} sai como {@code UnicidadeVioladaException(AUTORIZACAO)} (D30). */
@Component
class AutorizacaoPersistenceAdapter implements AutorizacaoRepositoryPort {

    private final AutorizacaoJpaRepository repository;

    AutorizacaoPersistenceAdapter(AutorizacaoJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public Autorizacao salvar(Autorizacao a) {
        AutorizacaoEntity e = new AutorizacaoEntity();
        e.id = a.id();
        e.beneficiarioId = a.beneficiarioId();
        e.convenioId = a.convenioId();
        e.autorizacaoCentralId = a.autorizacaoCentralId();
        e.termoVersao = a.termoVersao();
        e.aceitoEm = a.aceitoEm();
        e.canal = a.canal();
        e.status = a.status();
        try {
            return paraDominio(repository.saveAndFlush(e));
        } catch (DataIntegrityViolationException violacao) {
            throw ViolacaoDeUnicidade.traduzir(violacao).orElseThrow(() -> violacao);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Autorizacao> buscar(String beneficiarioId, String convenioId) {
        return repository.findByBeneficiarioIdAndConvenioId(beneficiarioId, convenioId).map(this::paraDominio);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Autorizacao> listarPorBeneficiario(String beneficiarioId) {
        return repository.findByBeneficiarioId(beneficiarioId).stream().map(this::paraDominio).toList();
    }

    private Autorizacao paraDominio(AutorizacaoEntity e) {
        return new Autorizacao(e.id, e.beneficiarioId, e.convenioId, e.autorizacaoCentralId, e.termoVersao,
                e.aceitoEm, e.canal, e.status);
    }
}

package br.com.portabilidade.application.port.out;

import br.com.portabilidade.domain.autorizacao.Autorizacao;
import java.util.List;
import java.util.Optional;

public interface AutorizacaoRepositoryPort {

    Autorizacao salvar(Autorizacao autorizacao);

    Optional<Autorizacao> buscar(String beneficiarioId, String convenioId);

    List<Autorizacao> listarPorBeneficiario(String beneficiarioId);
}

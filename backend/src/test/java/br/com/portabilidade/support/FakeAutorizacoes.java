package br.com.portabilidade.support;

import br.com.portabilidade.application.port.out.AutorizacaoRepositoryPort;
import br.com.portabilidade.domain.autorizacao.Autorizacao;
import br.com.portabilidade.domain.autorizacao.StatusAutorizacao;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Autorizações em memória para testes unitários. */
public final class FakeAutorizacoes implements AutorizacaoRepositoryPort {

    public final List<Autorizacao> salvas = new ArrayList<>();

    public FakeAutorizacoes com(String beneficiarioId, String convenioId) {
        salvas.add(new Autorizacao(UUID.randomUUID(), beneficiarioId, convenioId, "AUT-" + convenioId, "v1",
                Instant.parse("2026-12-01T10:00:00Z"), "WEB", StatusAutorizacao.ATIVA));
        return this;
    }

    @Override
    public Autorizacao salvar(Autorizacao autorizacao) {
        salvas.add(autorizacao);
        return autorizacao;
    }

    @Override
    public Optional<Autorizacao> buscar(String beneficiarioId, String convenioId) {
        return salvas.stream().filter(a -> a.beneficiarioId().equals(beneficiarioId)
                && a.convenioId().equals(convenioId)).findFirst();
    }

    @Override
    public List<Autorizacao> listarPorBeneficiario(String beneficiarioId) {
        return salvas.stream().filter(a -> a.beneficiarioId().equals(beneficiarioId)).toList();
    }
}

package br.com.portabilidade.support;

import br.com.portabilidade.application.port.out.CarteiraRepositoryPort;
import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import java.util.ArrayList;
import java.util.List;

public final class FakeCarteira implements CarteiraRepositoryPort {

    public final List<CarteiraRecebivel> itens = new ArrayList<>();
    /** Se preenchida, {@code incluir} lança (carteira fora do ar). */
    public RuntimeException falha;

    @Override
    public void incluir(List<CarteiraRecebivel> novos) {
        if (falha != null) {
            throw falha;
        }
        itens.addAll(novos);
    }

    @Override
    public List<CarteiraRecebivel> listarPorBeneficiario(String beneficiarioId) {
        return itens.stream().filter(c -> c.beneficiarioId().equals(beneficiarioId)).toList();
    }
}

package br.com.portabilidade.application.port.out;

import br.com.portabilidade.domain.operacao.CarteiraRecebivel;
import java.util.List;

public interface CarteiraRepositoryPort {

    void incluir(List<CarteiraRecebivel> itens);

    List<CarteiraRecebivel> listarPorBeneficiario(String beneficiarioId);
}

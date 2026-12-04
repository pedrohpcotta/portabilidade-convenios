package br.com.portabilidade.support;

import br.com.portabilidade.application.port.out.central.AutorizacaoCentral;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import br.com.portabilidade.application.port.out.central.CentralIntegracaoException;
import br.com.portabilidade.application.port.out.central.ConvenioCentral;
import br.com.portabilidade.application.port.out.central.EnvioAceito;
import br.com.portabilidade.application.port.out.central.EnvioOperacao;
import br.com.portabilidade.application.port.out.central.ParcelaCentral;
import br.com.portabilidade.application.port.out.central.StatusCentral;
import java.util.ArrayList;
import java.util.List;

/** Central em memória para testes unitários dos casos de uso. Conta as chamadas e lança a falha configurada. */
public final class FakeCentral implements CentralConveniosPort {

    public List<ConvenioCentral> convenios = List.of();
    public List<ParcelaCentral> agenda = List.of();
    public CentralIntegracaoException falhaConvenios;
    public CentralIntegracaoException falhaAgenda;
    public int chamadasConvenios;
    public final List<String> agendasConsultadas = new ArrayList<>();

    @Override
    public List<ConvenioCentral> listarConvenios() {
        chamadasConvenios++;
        if (falhaConvenios != null) {
            throw falhaConvenios;
        }
        return convenios;
    }

    @Override
    public AutorizacaoCentral registrarAutorizacao(String beneficiarioId, String convenioId) {
        throw new UnsupportedOperationException("não usado nos testes unitários");
    }

    @Override
    public List<ParcelaCentral> consultarAgenda(String beneficiarioId) {
        agendasConsultadas.add(beneficiarioId);
        if (falhaAgenda != null) {
            throw falhaAgenda;
        }
        return agenda;
    }

    @Override
    public EnvioAceito enviarOperacao(EnvioOperacao envio) {
        throw new UnsupportedOperationException("o envio é da Fase 5");
    }

    @Override
    public StatusCentral consultarStatus(String protocolo) {
        throw new UnsupportedOperationException("a consulta é da Fase 5");
    }
}

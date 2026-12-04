package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.port.in.ConfiguracaoPublica;
import br.com.portabilidade.application.port.in.ConsultarConfiguracao;
import org.springframework.stereotype.Service;

/** Expõe ao frontend o credor cessionário e a versão do termo usados pelos casos de uso (D68). */
@Service
public class ConsultarConfiguracaoUseCase implements ConsultarConfiguracao {

    private final ConfiguracaoAplicacao config;

    public ConsultarConfiguracaoUseCase(ConfiguracaoAplicacao config) {
        this.config = config;
    }

    @Override
    public ConfiguracaoPublica consultar() {
        return new ConfiguracaoPublica(config.credorCessionario(), config.termoVersao());
    }
}

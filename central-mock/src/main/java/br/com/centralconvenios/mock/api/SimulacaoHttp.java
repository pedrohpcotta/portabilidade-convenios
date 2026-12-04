package br.com.centralconvenios.mock.api;

import br.com.centralconvenios.mock.security.HmacHeaders;
import br.com.centralconvenios.mock.simulation.Falha;
import br.com.centralconvenios.mock.simulation.Pausador;
import br.com.centralconvenios.mock.simulation.SimulacaoService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Traduz a falha sorteada para o efeito HTTP (04 §Falhas aleatórias, D9). */
@Component
public class SimulacaoHttp {

    private static final Logger log = LoggerFactory.getLogger(SimulacaoHttp.class);

    private final SimulacaoService simulacao;
    private final Pausador pausador;

    public SimulacaoHttp(SimulacaoService simulacao, Pausador pausador) {
        this.simulacao = simulacao;
        this.pausador = pausador;
    }

    /**
     * Aplica as falhas que acontecem antes de processar. Lança a exceção da falha ou devolve {@code true}
     * quando a resposta deve sair com a assinatura corrompida (o chamador decide o que responder sem processar).
     */
    public boolean aplicarAntesDeProcessar(Falha falha, HttpServletRequest request) {
        switch (falha) {
            case INDISPONIVEL -> {
                log.info("Simulação: indisponibilidade em {}", request.getRequestURI());
                throw new CentralException(HttpStatus.SERVICE_UNAVAILABLE, "CENTRAL_INDISPONIVEL",
                        "Central de Convênios indisponível (simulado).");
            }
            case TIMEOUT -> {
                log.info("Simulação: timeout em {}", request.getRequestURI());
                pausar();
                throw new CentralException(HttpStatus.GATEWAY_TIMEOUT, "CENTRAL_TIMEOUT",
                        "Central de Convênios não respondeu a tempo (simulado).");
            }
            case RESPOSTA_INVALIDA -> {
                log.info("Simulação: resposta inválida em {}", request.getRequestURI());
                if (simulacao.corpoMalformado()) {
                    throw new RespostaMalformadaException();
                }
                corromperAssinatura(request);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    public void corromperAssinatura(HttpServletRequest request) {
        request.setAttribute(HmacHeaders.ATRIBUTO_CORROMPER_ASSINATURA, Boolean.TRUE);
    }

    public void pausar() {
        pausador.pausar(simulacao.duracaoTimeout());
    }
}

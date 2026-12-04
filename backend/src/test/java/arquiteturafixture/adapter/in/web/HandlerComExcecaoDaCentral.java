package arquiteturafixture.adapter.in.web;

import arquiteturafixture.application.port.out.central.CentralForaFixtureException;
import arquiteturafixture.application.port.out.central.CentralIntegracaoException;

/** FIXTURE permitida: handler traduzindo as falhas da Central (06 §4, D42). */
public class HandlerComExcecaoDaCentral {

    String traduzir(CentralIntegracaoException ex) {
        return ex instanceof CentralForaFixtureException ? "503" : "502";
    }
}

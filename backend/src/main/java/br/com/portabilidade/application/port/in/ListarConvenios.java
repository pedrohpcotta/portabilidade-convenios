package br.com.portabilidade.application.port.in;

import java.util.List;

/** GET /convenios: lista da Central com cache em memória de 10 min (05 §Convênios). */
public interface ListarConvenios {

    List<Convenio> listar();
}

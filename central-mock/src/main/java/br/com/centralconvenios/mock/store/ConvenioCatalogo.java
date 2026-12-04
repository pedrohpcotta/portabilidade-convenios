package br.com.centralconvenios.mock.store;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Convênios fixos da Central (04 §Geração da agenda). */
@Component
public class ConvenioCatalogo {

    private static final List<Convenio> CONVENIOS = List.of(
            new Convenio("CONV-001", "Governo do Estado — Servidores"),
            new Convenio("CONV-002", "Prefeitura Municipal — Servidores"),
            new Convenio("CONV-003", "Aposentados e Pensionistas"),
            new Convenio("CONV-004", "Forças Armadas — Militares"));

    public List<Convenio> todos() {
        return CONVENIOS;
    }

    public Optional<Convenio> buscar(String convenioId) {
        return CONVENIOS.stream().filter(c -> c.convenioId().equals(convenioId)).findFirst();
    }
}

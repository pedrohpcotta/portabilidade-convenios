package br.com.centralconvenios.mock.api;

import br.com.centralconvenios.mock.store.Convenio;
import br.com.centralconvenios.mock.store.ConvenioCatalogo;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** [ext] {@code GET /convenios} (04). Sem falhas aleatórias. */
@RestController
public class ConvenioController {

    private final ConvenioCatalogo catalogo;

    public ConvenioController(ConvenioCatalogo catalogo) {
        this.catalogo = catalogo;
    }

    @GetMapping("/convenios")
    public List<Convenio> listar() {
        return catalogo.todos();
    }
}

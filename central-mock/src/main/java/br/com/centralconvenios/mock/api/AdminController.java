package br.com.centralconvenios.mock.api;

import br.com.centralconvenios.mock.simulation.SimulacaoProperties;
import br.com.centralconvenios.mock.simulation.SimulacaoService;
import br.com.centralconvenios.mock.store.AgendaStore;
import br.com.centralconvenios.mock.store.AutorizacaoStore;
import br.com.centralconvenios.mock.store.OperacaoStore;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** [ext] Admin da simulação (04): sem HMAC, só para demo e testes. */
@RestController
@RequestMapping("/admin/simulacao")
public class AdminController {

    private static final Logger log = LoggerFactory.getLogger(AdminController.class);

    private final SimulacaoService simulacao;
    private final AutorizacaoStore autorizacoes;
    private final AgendaStore agendas;
    private final OperacaoStore operacoes;

    public AdminController(SimulacaoService simulacao, AutorizacaoStore autorizacoes, AgendaStore agendas,
                           OperacaoStore operacoes) {
        this.simulacao = simulacao;
        this.autorizacoes = autorizacoes;
        this.agendas = agendas;
        this.operacoes = operacoes;
    }

    @GetMapping
    public SimulacaoProperties consultar() {
        return simulacao.config();
    }

    /** Substitui a configuração inteira (corpo = SimulacaoProperties), validando as faixas. */
    @PutMapping
    public SimulacaoProperties alterar(@Valid @RequestBody SimulacaoProperties nova) {
        simulacao.atualizar(nova);
        log.info("Simulação alterada: {}", nova);
        return simulacao.config();
    }

    /** Limpa todo o estado em memória e restaura a configuração padrão. */
    @PostMapping("/reset")
    public SimulacaoProperties reset() {
        operacoes.limpar();
        agendas.limpar();
        autorizacoes.limpar();
        simulacao.restaurarPadrao();
        log.info("Simulação resetada: estado em memória limpo e configuração padrão restaurada");
        return simulacao.config();
    }
}

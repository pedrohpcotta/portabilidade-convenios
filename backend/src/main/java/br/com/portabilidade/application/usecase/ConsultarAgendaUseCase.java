package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.port.in.ConsultarAgenda;
import br.com.portabilidade.application.port.in.Convenio;
import br.com.portabilidade.application.port.in.ListarConvenios;
import br.com.portabilidade.application.port.out.central.ParcelaCentral;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * RF-02: agenda avaliada + nome do convênio (D35, lista em cache) e ordenada por {@code dataDesconto} asc, com
 * desempate por {@code parcelaId} (CA-02.4).
 */
@Service
public class ConsultarAgendaUseCase implements ConsultarAgenda {

    private static final Comparator<ParcelaAgenda> ORDEM = Comparator.comparing(ParcelaAgenda::dataDesconto)
            .thenComparing(ParcelaAgenda::parcelaId);

    private final AvaliacaoAgenda avaliacao;
    private final ListarConvenios convenios;

    ConsultarAgendaUseCase(AvaliacaoAgenda avaliacao, ListarConvenios convenios) {
        this.avaliacao = avaliacao;
        this.convenios = convenios;
    }

    @Override
    public AgendaConsultada consultar(String beneficiarioId) {
        AvaliacaoAgenda.Avaliacao avaliada = avaliacao.avaliar(beneficiarioId);
        Map<String, String> nomes = convenios.listar().stream()
                .collect(Collectors.toMap(Convenio::convenioId, Convenio::nome, (a, b) -> a));
        List<ParcelaAgenda> parcelas = avaliada.parcelas().stream()
                .map(a -> {
                    ParcelaCentral p = a.parcela();
                    return new ParcelaAgenda(p.parcelaId(), p.convenioId(), nomes.get(p.convenioId()), p.valor(),
                            p.dataDesconto(), p.status(), p.credorAtual(), a.elegivel(), a.motivo().orElse(null));
                })
                .sorted(ORDEM)
                .toList();
        return new AgendaConsultada(beneficiarioId, avaliada.consultadaEm(), parcelas);
    }
}

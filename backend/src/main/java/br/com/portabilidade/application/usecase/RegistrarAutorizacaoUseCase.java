package br.com.portabilidade.application.usecase;

import br.com.portabilidade.application.erro.AceiteTermoObrigatorioException;
import br.com.portabilidade.application.erro.DadosInvalidosException;
import br.com.portabilidade.application.port.in.ListarConvenios;
import br.com.portabilidade.application.port.in.RegistrarAutorizacao;
import br.com.portabilidade.application.port.out.AutorizacaoRepositoryPort;
import br.com.portabilidade.application.port.out.UnicidadeVioladaException;
import br.com.portabilidade.application.port.out.central.AutorizacaoCentral;
import br.com.portabilidade.application.port.out.central.CentralConveniosPort;
import br.com.portabilidade.domain.autorizacao.Autorizacao;
import br.com.portabilidade.domain.autorizacao.StatusAutorizacao;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * RF-01. A chamada à Central acontece fora de transação; só um opt-in aceito pela Central é gravado (CA-01.5, I-14).
 * Opt-in concorrente do mesmo par: a Central é idempotente pela chave natural e o perdedor da corrida no
 * {@code uk_autorizacao} relê o registro do vencedor.
 */
@Service
public class RegistrarAutorizacaoUseCase implements RegistrarAutorizacao {

    /** {@code System.Logger} (java.*): a aplicação não depende de SLF4J (A-01); o Boot faz a ponte JUL → SLF4J. */
    private static final System.Logger log = System.getLogger(RegistrarAutorizacaoUseCase.class.getName());
    static final String CANAL = "WEB";

    private final AutorizacaoRepositoryPort autorizacoes;
    private final CentralConveniosPort central;
    private final ListarConvenios convenios;
    private final Clock clock;
    private final String termoVersao;

    public RegistrarAutorizacaoUseCase(AutorizacaoRepositoryPort autorizacoes, CentralConveniosPort central,
                                       ListarConvenios convenios, Clock clock, ConfiguracaoAplicacao config) {
        this.autorizacoes = autorizacoes;
        this.central = central;
        this.convenios = convenios;
        this.clock = clock;
        this.termoVersao = config.termoVersao();
    }

    @Override
    public ResultadoAutorizacao registrar(String beneficiarioId, String convenioId, Boolean aceiteTermo) {
        if (!Boolean.TRUE.equals(aceiteTermo)) {
            throw new AceiteTermoObrigatorioException();
        }
        Optional<Autorizacao> existente = autorizacoes.buscar(beneficiarioId, convenioId);
        if (existente.isPresent()) {
            return new ResultadoAutorizacao(existente.get(), false);
        }
        if (convenios.listar().stream().noneMatch(c -> c.convenioId().equals(convenioId))) {
            throw new DadosInvalidosException("convenioId", "convênio inexistente");
        }
        AutorizacaoCentral naCentral = central.registrarAutorizacao(beneficiarioId, convenioId);
        Autorizacao nova = new Autorizacao(UUID.randomUUID(), beneficiarioId, convenioId, naCentral.autorizacaoId(),
                termoVersao, clock.instant().truncatedTo(ChronoUnit.MICROS), CANAL, StatusAutorizacao.ATIVA);
        try {
            Autorizacao salva = autorizacoes.salvar(nova);
            log.log(System.Logger.Level.INFO, "Autorização registrada: id={0} convenio={1} autorizacaoCentral={2}",
                    salva.id(), convenioId, salva.autorizacaoCentralId());
            return new ResultadoAutorizacao(salva, true);
        } catch (UnicidadeVioladaException e) {
            if (e.restricao() != UnicidadeVioladaException.Restricao.AUTORIZACAO) {
                throw e;
            }
            log.log(System.Logger.Level.INFO,
                    "Opt-in concorrente do mesmo par: devolvendo o registro já gravado (convenio={0})", convenioId);
            return new ResultadoAutorizacao(autorizacoes.buscar(beneficiarioId, convenioId).orElseThrow(), false);
        }
    }

    @Override
    public List<Autorizacao> listar(String beneficiarioId) {
        return autorizacoes.listarPorBeneficiario(beneficiarioId);
    }
}

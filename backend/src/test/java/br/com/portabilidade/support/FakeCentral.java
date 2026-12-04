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

    /** Respostas do envio, em ordem: {@link EnvioAceito} ou {@link RuntimeException} (lançada). A última se repete. */
    public final java.util.Deque<Object> respostasEnvio = new java.util.ArrayDeque<>();
    public final List<EnvioOperacao> envios = new ArrayList<>();

    /** Respostas da consulta, em ordem: {@link StatusCentral} ou {@link RuntimeException}. A última se repete. */
    public final java.util.Deque<Object> respostasStatus = new java.util.ArrayDeque<>();
    public final List<String> consultas = new ArrayList<>();

    @Override
    public EnvioAceito enviarOperacao(EnvioOperacao envio) {
        envios.add(envio);
        return (EnvioAceito) proxima(respostasEnvio);
    }

    @Override
    public StatusCentral consultarStatus(String protocolo) {
        consultas.add(protocolo);
        return (StatusCentral) proxima(respostasStatus);
    }

    private static Object proxima(java.util.Deque<Object> respostas) {
        if (respostas.isEmpty()) {
            throw new IllegalStateException("resposta da Central não configurada no teste");
        }
        Object r = respostas.size() > 1 ? respostas.poll() : respostas.peek();
        if (r instanceof RuntimeException e) {
            throw e;
        }
        return r;
    }
}

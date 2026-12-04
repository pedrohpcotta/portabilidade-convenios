package br.com.portabilidade.domain.operacao;

import static br.com.portabilidade.domain.operacao.StatusOperacao.CONCLUIDA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.CONFIRMADA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.EXPIRADA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.FALHA_ENVIO;
import static br.com.portabilidade.domain.operacao.StatusOperacao.PENDENTE;
import static br.com.portabilidade.domain.operacao.StatusOperacao.REJEITADA;
import static br.com.portabilidade.domain.operacao.StatusOperacao.SOLICITADA;

import br.com.portabilidade.domain.shared.DomainException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Agregado da portabilidade (03-domain-model.md, D15–D19). Java puro. Cada comportamento valida o status
 * ANTES de mutar (estado intacto se inválido), recebe {@code agora} e devolve a lista imutável de eventos gerados.
 * Toda mudança de status passa por {@link #transicionar}.
 */
public final class Operacao {

    private final UUID id;
    private final String idempotencyKey;
    private final String requestHash;
    private final String beneficiarioId;
    private final List<ParcelaOperacao> parcelas;
    private final String credorCessionario;
    private final ContaRecebimento contaRecebimento;
    private final Instant criadaEm;
    private final long version;
    private String protocolo;
    private StatusOperacao status;
    private String motivoRejeicao;
    private int tentativasEnvio;
    private int tentativasConsulta;
    private Instant proximaTentativaEm;
    private Instant prazoConsultaAte;
    private Instant atualizadaEm;

    private Operacao(DadosOperacao d) {
        this.id = Objects.requireNonNull(d.id(), "id");
        this.idempotencyKey = Objects.requireNonNull(d.idempotencyKey(), "idempotencyKey");
        this.requestHash = Objects.requireNonNull(d.requestHash(), "requestHash");
        this.beneficiarioId = Objects.requireNonNull(d.beneficiarioId(), "beneficiarioId");
        this.parcelas = d.parcelas();
        this.credorCessionario = Objects.requireNonNull(d.credorCessionario(), "credorCessionario");
        this.contaRecebimento = Objects.requireNonNull(d.contaRecebimento(), "contaRecebimento");
        this.criadaEm = Objects.requireNonNull(d.criadaEm(), "criadaEm");
        this.version = d.version();
        this.protocolo = d.protocolo();
        this.status = Objects.requireNonNull(d.status(), "status");
        this.motivoRejeicao = d.motivoRejeicao();
        this.tentativasEnvio = d.tentativasEnvio();
        this.tentativasConsulta = d.tentativasConsulta();
        this.proximaTentativaEm = d.proximaTentativaEm();
        this.prazoConsultaAte = d.prazoConsultaAte();
        this.atualizadaEm = Objects.requireNonNull(d.atualizadaEm(), "atualizadaEm");
        validarParcelas(parcelas);
    }

    public static OperacaoCriada solicitar(UUID id, String idempotencyKey, String requestHash, String beneficiarioId,
                                           List<ParcelaOperacao> parcelas, String credorCessionario,
                                           ContaRecebimento conta, Instant agora) {
        Objects.requireNonNull(agora, "agora");
        Objects.requireNonNull(parcelas, "parcelas");
        Operacao op = new Operacao(new DadosOperacao(id, idempotencyKey, requestHash, beneficiarioId, parcelas,
                credorCessionario, conta, null, SOLICITADA, null, 0, 0, agora, null, agora, agora, 0));
        Map<String, Object> detalhe = new LinkedHashMap<>();
        detalhe.put("parcelas", op.parcelaIds());
        detalhe.put("valorTotal", op.valorTotal());
        detalhe.put("contaMascarada", conta.mascarada());
        return new OperacaoCriada(op, List.of(EventoOperacao.de(TipoEvento.OPERACAO_SOLICITADA, null, SOLICITADA,
                detalhe, agora)));
    }

    public static Operacao reconstituir(DadosOperacao dados) {
        return new Operacao(dados);
    }

    public DadosOperacao dados() {
        return new DadosOperacao(id, idempotencyKey, requestHash, beneficiarioId, parcelas, credorCessionario,
                contaRecebimento, protocolo, status, motivoRejeicao, tentativasEnvio, tentativasConsulta,
                proximaTentativaEm, prazoConsultaAte, criadaEm, atualizadaEm, version);
    }

    public UUID id() {
        return id;
    }

    public StatusOperacao status() {
        return status;
    }

    public List<String> parcelaIds() {
        return parcelas.stream().map(ParcelaOperacao::parcelaId).toList();
    }

    public BigDecimal valorTotal() {
        return parcelas.stream().map(ParcelaOperacao::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ---- comportamentos -------------------------------------------------------------------------------------

    public List<EventoOperacao> registrarRequisicaoDuplicada(String idempotencyKey, Instant agora) {
        Objects.requireNonNull(agora, "agora");
        return List.of(EventoOperacao.de(TipoEvento.REQUISICAO_DUPLICADA_IGNORADA, status, status,
                Map.of("idempotencyKey", idempotencyKey), agora));
    }

    public List<EventoOperacao> registrarFalhaEnvio(ErroIntegracao erro, boolean retentavel, Instant proximaTentativa,
                                                    Instant agora, LimitesEnvio limites) {
        exigirStatus("registrarFalhaEnvio", SOLICITADA);
        Objects.requireNonNull(erro, "erro");
        Objects.requireNonNull(limites, "limites");
        int tentativa = tentativasEnvio + 1;
        if (retentavel && tentativa < limites.maxTentativas()) {
            Objects.requireNonNull(proximaTentativa, "proximaTentativa");
            tentativasEnvio = tentativa;
            proximaTentativaEm = proximaTentativa;
            atualizadaEm = agora;
            return List.of(evento(TipoEvento.ENVIO_TENTATIVA_FALHOU, status, falhaDetalhe(tentativa, erro,
                    proximaTentativa), agora));
        }
        tentativasEnvio = tentativa;
        StatusOperacao anterior = transicionar(FALHA_ENVIO, agora);
        Map<String, Object> detalhe = new LinkedHashMap<>();
        detalhe.put("motivo", retentavel ? "TENTATIVAS_ESGOTADAS" : "NAO_RETENTAVEL");
        detalhe.put("ultimoErro", erro.comoDetalhe());
        return List.of(evento(TipoEvento.ENVIO_FALHOU_DEFINITIVO, anterior, detalhe, agora));
    }

    public List<EventoOperacao> aceitarProtocolo(String protocolo, boolean replay, Instant proximaConsulta,
                                                 Instant agora, LimitesConsulta limites) {
        exigirStatus("aceitarProtocolo", SOLICITADA);
        exigirTexto(protocolo, "protocolo");
        Objects.requireNonNull(proximaConsulta, "proximaConsulta");
        Objects.requireNonNull(limites, "limites");
        StatusOperacao anterior = transicionar(PENDENTE, agora);
        this.protocolo = protocolo;
        this.prazoConsultaAte = agora.plus(limites.prazoMaximo());
        this.proximaTentativaEm = proximaConsulta;
        Map<String, Object> detalhe = new LinkedHashMap<>();
        detalhe.put("httpStatus", 202);
        detalhe.put("protocolo", protocolo);
        detalhe.put("replay", replay);
        return List.of(evento(TipoEvento.ENVIO_ACEITO, anterior, detalhe, agora));
    }

    public List<EventoOperacao> rejeitar(String motivo, FaseRejeicao fase, int httpStatus, Instant agora) {
        exigirStatus("rejeitar", SOLICITADA, PENDENTE);
        exigirTexto(motivo, "motivo");
        Objects.requireNonNull(fase, "fase");
        StatusOperacao anterior = transicionar(REJEITADA, agora);
        this.motivoRejeicao = motivo;
        Map<String, Object> detalhe = new LinkedHashMap<>();
        detalhe.put("httpStatus", httpStatus);
        detalhe.put("motivoRejeicao", motivo);
        detalhe.put("fase", fase.name());
        return List.of(evento(TipoEvento.OPERACAO_REJEITADA, anterior, detalhe, agora));
    }

    public List<EventoOperacao> registrarConsultaPendente(Instant proxima, Instant agora, LimitesConsulta limites) {
        exigirStatus("registrarConsultaPendente", PENDENTE);
        Objects.requireNonNull(proxima, "proxima");
        Objects.requireNonNull(limites, "limites");
        tentativasConsulta++;
        proximaTentativaEm = proxima;
        atualizadaEm = agora;
        return expirarSeEstourou(agora, limites).map(List::of).orElse(List.of());
    }

    public List<EventoOperacao> registrarFalhaConsulta(ErroIntegracao erro, Instant proxima, Instant agora,
                                                       LimitesConsulta limites) {
        exigirStatus("registrarFalhaConsulta", PENDENTE);
        Objects.requireNonNull(erro, "erro");
        Objects.requireNonNull(proxima, "proxima");
        Objects.requireNonNull(limites, "limites");
        tentativasConsulta++;
        proximaTentativaEm = proxima;
        atualizadaEm = agora;
        List<EventoOperacao> eventos = new ArrayList<>();
        eventos.add(evento(TipoEvento.CONSULTA_FALHOU, status, falhaDetalhe(tentativasConsulta, erro, proxima), agora));
        expirarSeEstourou(agora, limites).ifPresent(eventos::add);
        return List.copyOf(eventos);
    }

    public List<EventoOperacao> confirmar(Instant agora) {
        exigirStatus("confirmar", PENDENTE);
        StatusOperacao anterior = transicionar(CONFIRMADA, agora);
        Map<String, Object> detalhe = new LinkedHashMap<>();
        detalhe.put("httpStatus", 200);
        detalhe.put("protocolo", protocolo);
        return List.of(evento(TipoEvento.OPERACAO_CONFIRMADA, anterior, detalhe, agora));
    }

    public List<EventoOperacao> concluir(Instant agora) {
        exigirStatus("concluir", CONFIRMADA);
        StatusOperacao anterior = transicionar(CONCLUIDA, agora);
        Map<String, Object> detalhe = new LinkedHashMap<>();
        detalhe.put("parcelas", parcelaIds());
        detalhe.put("contaMascarada", contaRecebimento.mascarada());
        return List.of(evento(TipoEvento.CONTA_RECEBIMENTO_ATUALIZADA, anterior, detalhe, agora));
    }

    public List<EventoOperacao> reenviar(Instant agora) {
        exigirStatus("reenviar", FALHA_ENVIO);
        StatusOperacao anterior = transicionar(SOLICITADA, agora);
        tentativasEnvio = 0;
        proximaTentativaEm = agora;
        return List.of(evento(TipoEvento.REENVIO_SOLICITADO, anterior, Map.of(), agora));
    }

    public List<EventoOperacao> reconsultar(Instant agora, LimitesConsulta limites) {
        exigirStatus("reconsultar", EXPIRADA);
        Objects.requireNonNull(limites, "limites");
        StatusOperacao anterior = transicionar(PENDENTE, agora);
        tentativasConsulta = 0;
        prazoConsultaAte = agora.plus(limites.prazoMaximo());
        proximaTentativaEm = agora;
        return List.of(evento(TipoEvento.RECONSULTA_SOLICITADA, anterior, Map.of(), agora));
    }

    // ---- internos -------------------------------------------------------------------------------------------

    /** Único ponto de mudança de status. Status sem worker zeram {@code proximaTentativaEm}. Devolve o anterior. */
    private StatusOperacao transicionar(StatusOperacao novo, Instant agora) {
        Objects.requireNonNull(agora, "agora");
        if (!status.podeTransicionarPara(novo)) {
            throw new TransicaoInvalidaException(status, "transicionar para " + novo);
        }
        StatusOperacao anterior = status;
        status = novo;
        atualizadaEm = agora;
        if (novo != SOLICITADA && novo != PENDENTE) {
            proximaTentativaEm = null;
        }
        return anterior;
    }

    private Optional<EventoOperacao> expirarSeEstourou(Instant agora, LimitesConsulta limites) {
        boolean esgotou = tentativasConsulta >= limites.maxTentativas();
        boolean venceu = prazoConsultaAte != null && agora.isAfter(prazoConsultaAte);
        if (!esgotou && !venceu) {
            return Optional.empty();
        }
        StatusOperacao anterior = transicionar(EXPIRADA, agora);
        Map<String, Object> detalhe = new LinkedHashMap<>();
        detalhe.put("tentativas", tentativasConsulta);
        detalhe.put("prazo", prazoConsultaAte);
        return Optional.of(evento(TipoEvento.OPERACAO_EXPIRADA, anterior, detalhe, agora));
    }

    private void exigirStatus(String acao, StatusOperacao... permitidos) {
        for (StatusOperacao p : permitidos) {
            if (status == p) {
                return;
            }
        }
        throw new TransicaoInvalidaException(status, acao);
    }

    private EventoOperacao evento(TipoEvento tipo, StatusOperacao anterior, Map<String, Object> detalhe,
                                  Instant agora) {
        return EventoOperacao.de(tipo, anterior, status, detalhe, agora);
    }

    private static Map<String, Object> falhaDetalhe(int tentativa, ErroIntegracao erro, Instant proxima) {
        Map<String, Object> detalhe = new LinkedHashMap<>();
        detalhe.put("tentativa", tentativa);
        detalhe.put("erro", erro.comoDetalhe());
        detalhe.put("proximaTentativaEm", proxima);
        return detalhe;
    }

    private static void validarParcelas(List<ParcelaOperacao> parcelas) {
        if (parcelas.isEmpty()) {
            throw new DomainException("A operação precisa de ao menos uma parcela");
        }
        if (new HashSet<>(parcelas.stream().map(ParcelaOperacao::parcelaId).toList()).size() != parcelas.size()) {
            throw new DomainException("A operação não pode repetir parcelas");
        }
    }

    private static void exigirTexto(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException(campo + " é obrigatório");
        }
    }
}

package br.com.portabilidade.domain.operacao;

/** Momento da rejeição pela Central: síncrona no envio (422) ou assíncrona na consulta. */
public enum FaseRejeicao {
    ENVIO, CONSULTA
}
